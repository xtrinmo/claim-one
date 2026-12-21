use std::{
    fs::{self, OpenOptions},
    io::Write,
    path::PathBuf,
    sync::{Mutex, OnceLock},
    time::{Duration, Instant, SystemTime, UNIX_EPOCH},
};

use argon2::{Algorithm, Argon2, Params, Version};
use base64::{engine::general_purpose::STANDARD, Engine as _};
use chacha20poly1305::{aead::{Aead, Payload}, KeyInit, XChaCha20Poly1305, XNonce};
use data_encoding::BASE32_NOPAD;
use hmac::{Hmac, Mac};
use jni::{objects::{JClass, JString}, sys::{jboolean, jstring}, JNIEnv};
use rand::{rngs::OsRng, RngCore};
use serde::{Deserialize, Serialize};
use sha1::Sha1;
use sha2::{Sha256, Sha512};
use zeroize::{Zeroize, ZeroizeOnDrop, Zeroizing};

const FORMAT_VERSION: u8 = 1;
const AAD: &[u8] = b"Claim One encrypted vault v1";
const LEGACY_AAD: &[u8] = &[0x46, 0x72, 0x65, 0x65, 0x56, 0x61, 0x75, 0x6c, 0x74, 0x20, 0x65, 0x6e, 0x63, 0x72, 0x79, 0x70, 0x74, 0x65, 0x64, 0x20, 0x76, 0x61, 0x75, 0x6c, 0x74, 0x20, 0x76, 0x31];
const AUTO_LOCK: Duration = Duration::from_secs(120);
type HmacSha1 = Hmac<Sha1>;
type HmacSha256 = Hmac<Sha256>;
type HmacSha512 = Hmac<Sha512>;

static VAULT: OnceLock<Mutex<Option<VaultManager>>> = OnceLock::new();
fn global_vault() -> &'static Mutex<Option<VaultManager>> {
    VAULT.get_or_init(|| Mutex::new(None))
}

#[derive(Serialize, Deserialize)]
struct Envelope {
    version: u8,
    salt: String,
    nonce: String,
    ciphertext: String,
}

#[derive(Serialize, Deserialize, Zeroize, ZeroizeOnDrop)]
struct VaultData {
    version: u8,
    accounts: Vec<AccountRecord>,
}

#[derive(Serialize, Deserialize, Zeroize, ZeroizeOnDrop)]
struct AccountRecord {
    id: String,
    account_type: String,
    #[serde(default)]
    account_name: String,
    username: String,
    #[serde(default)]
    password: String,
    totp_secret: String,
    #[serde(default = "default_totp_algorithm")]
    totp_algorithm: String,
    #[serde(default = "default_totp_digits")]
    totp_digits: u32,
    #[serde(default = "default_totp_period")]
    totp_period: u64,
    backup_codes: Vec<String>,
    #[serde(default)]
    passkey_enabled: Option<bool>,
    notes: String,
    #[serde(default)]
    logged_in: bool,
}

#[derive(Deserialize, Zeroize, ZeroizeOnDrop)]
struct AccountInput {
    id: String,
    #[serde(alias = "accountType")]
    account_type: String,
    #[serde(default, alias = "accountName")]
    account_name: String,
    username: String,
    #[serde(default)]
    password: String,
    #[serde(default, alias = "totpInput", alias = "totpSecret")]
    totp_secret: String,
    #[serde(default = "default_totp_algorithm", alias = "totpAlgorithm")]
    totp_algorithm: String,
    #[serde(default = "default_totp_digits", alias = "totpDigits")]
    totp_digits: u32,
    #[serde(default = "default_totp_period", alias = "totpPeriod")]
    totp_period: u64,
    #[serde(default, alias = "backupCodes")]
    backup_codes: String,
    #[serde(default, alias = "passkeyEnabled")]
    passkey_enabled: Option<bool>,
    #[serde(default)]
    notes: String,
    #[serde(default, alias = "clearTotp")]
    clear_totp: bool,
    #[serde(default, alias = "clearBackupCodes")]
    clear_backup_codes: bool,
    #[serde(default, alias = "clearNotes")]
    clear_notes: bool,
    #[serde(default, alias = "loggedIn")]
    logged_in: bool,
}

#[derive(Serialize)]
struct VaultStatus {
    configured: bool,
    unlocked: bool,
}

#[derive(Serialize)]
struct AccountSummary {
    id: String,
    account_type: String,
    account_name: String,
    username: String,
    has_password: bool,
    has_totp: bool,
    totp_algorithm: String,
    totp_digits: u32,
    totp_period: u64,
    backup_code_count: usize,
    passkey_enabled: bool,
    notes: String,
    logged_in: bool,
}

#[derive(Serialize)]
struct CurrentTotp {
    code: String,
    seconds_left: u64,
}

#[derive(Serialize, Zeroize, ZeroizeOnDrop)]
struct LoginCredentials {
    username: String,
    password: String,
}

fn default_totp_algorithm() -> String { "SHA1".into() }
fn default_totp_digits() -> u32 { 6 }
fn default_totp_period() -> u64 { 30 }

impl AccountRecord {
    fn summary(&self) -> AccountSummary {
        AccountSummary {
            id: self.id.clone(),
            account_type: self.account_type.clone(),
            account_name: if self.account_name.is_empty() { self.account_type.clone() } else { self.account_name.clone() },
            username: self.username.clone(),
            has_password: !self.password.is_empty(),
            has_totp: !self.totp_secret.is_empty(),
            totp_algorithm: self.totp_algorithm.clone(),
            totp_digits: self.totp_digits,
            totp_period: self.totp_period,
            backup_code_count: self.backup_codes.len(),
            passkey_enabled: self.passkey_enabled.unwrap_or(false),
            notes: self.notes.clone(),
            logged_in: self.logged_in,
        }
    }
}

struct UnlockedVault {
    key: Zeroizing<[u8; 32]>,
    salt: [u8; 16],
    data: VaultData,
    last_activity: Instant,
}

struct VaultManager {
    path: PathBuf,
    unlocked: Option<UnlockedVault>,
}

impl VaultManager {
    fn new(path: PathBuf) -> Self { Self { path, unlocked: None } }

    fn status(&mut self) -> VaultStatus {
        self.lock_if_expired();
        VaultStatus { configured: self.path.exists(), unlocked: self.unlocked.is_some() }
    }

    fn lock_if_expired(&mut self) -> bool {
        let expired = self.unlocked.as_ref().map(|value| value.last_activity.elapsed() >= AUTO_LOCK).unwrap_or(false);
        if expired { self.lock(); }
        expired
    }

    fn lock(&mut self) { self.unlocked.take(); }

    fn create(&mut self, password: String) -> Result<(), String> {
        let password = Zeroizing::new(password);
        if password.chars().count() < 12 { return Err("Use a master password with at least 12 characters".into()); }
        if self.path.exists() { return Err("A vault already exists".into()); }
        let mut salt = [0_u8; 16];
        OsRng.fill_bytes(&mut salt);
        let key = derive_key(&password, &salt)?;
        let data = VaultData { version: FORMAT_VERSION, accounts: Vec::new() };
        let envelope = encrypt(&data, &salt, &*key)?;
        self.write_envelope(&envelope)?;
        self.unlocked = Some(UnlockedVault { key, salt, data, last_activity: Instant::now() });
        Ok(())
    }

    fn unlock(&mut self, password: String) -> Result<(), String> {
        let password = Zeroizing::new(password);
        let bytes = fs::read(&self.path).map_err(|error| format!("Could not open vault file: {error}"))?;
        let envelope: Envelope = serde_json::from_slice(&bytes).map_err(|_| "Vault file is invalid".to_string())?;
        let (salt, key, data) = decrypt(&envelope, &password)?;
        self.unlocked = Some(UnlockedVault { key, salt, data, last_activity: Instant::now() });
        self.persist()
    }

    fn save_account(&mut self, account_json: String) -> Result<AccountSummary, String> {
        let account_json = Zeroizing::new(account_json);
        let input = Zeroizing::new(serde_json::from_str::<AccountInput>(&account_json).map_err(|_| "Account data is invalid".to_string())?);
        let canonical = canonical_type(&input.account_type)?;
        if input.id.trim().is_empty() || input.username.trim().is_empty() {
            return Err("Account ID and username/email are required".into());
        }
        if canonical == "Steam" && !input.totp_secret.trim().is_empty() {
            return Err("Steam Guard is managed by Steam; save recovery codes only".into());
        }
        let algorithm = input.totp_algorithm.trim().to_ascii_uppercase();
        if !matches!(algorithm.as_str(), "SHA1" | "SHA256" | "SHA512") || !matches!(input.totp_digits, 6 | 8) || !(15..=120).contains(&input.totp_period) {
            return Err("Authenticator settings are invalid".into());
        }
        let replacement_totp = if input.totp_secret.trim().is_empty() { None } else { Some(secret_from_input(&input.totp_secret)?) };
        let replacement_codes: Vec<String> = input.backup_codes.lines().map(str::trim).filter(|line| !line.is_empty()).map(ToOwned::to_owned).collect();
        let account_id = input.id.clone();
        let unlocked = self.require_unlocked()?;
        unlocked.last_activity = Instant::now();
        let existing_position = unlocked.data.accounts.iter().position(|existing| existing.id == account_id);
        let previous = existing_position.map(|position| &unlocked.data.accounts[position]);
        let username = input.username.trim().to_string();
        let account_name = if input.account_name.trim().is_empty() { format!("{canonical} · {username}") } else { input.account_name.trim().to_string() };
        let record = AccountRecord {
            id: account_id.clone(),
            account_type: canonical.to_string(),
            account_name,
            username,
            password: if input.password.is_empty() { previous.map(|account| account.password.clone()).unwrap_or_default() } else { input.password.clone() },
            totp_secret: if input.clear_totp { String::new() } else { replacement_totp.or_else(|| previous.map(|account| account.totp_secret.clone())).unwrap_or_default() },
            totp_algorithm: algorithm,
            totp_digits: input.totp_digits,
            totp_period: input.totp_period,
            backup_codes: if input.clear_backup_codes { Vec::new() } else if !input.backup_codes.trim().is_empty() { replacement_codes } else { previous.map(|account| account.backup_codes.clone()).unwrap_or_default() },
            passkey_enabled: Some(input.passkey_enabled.unwrap_or_else(|| previous.and_then(|account| account.passkey_enabled).unwrap_or(false))),
            notes: if input.clear_notes { String::new() } else if input.notes.is_empty() { previous.map(|account| account.notes.clone()).unwrap_or_default() } else { input.notes.clone() },
            logged_in: input.logged_in,
        };
        if let Some(position) = existing_position {
            unlocked.data.accounts[position].zeroize();
            unlocked.data.accounts[position] = record;
        } else {
            unlocked.data.accounts.push(record);
        }
        let summary = unlocked.data.accounts.iter().find(|item| item.id == account_id).map(AccountRecord::summary)
            .ok_or_else(|| "Could not save account".to_string())?;
        self.persist()?;
        Ok(summary)
    }

    fn list_accounts(&mut self) -> Result<Vec<AccountSummary>, String> {
        let unlocked = self.require_unlocked()?;
        unlocked.last_activity = Instant::now();
        Ok(unlocked.data.accounts.iter().map(AccountRecord::summary).collect())
    }

    fn login_credentials(&mut self, id: &str) -> Result<LoginCredentials, String> {
        let unlocked = self.require_unlocked()?;
        unlocked.last_activity = Instant::now();
        let account = unlocked.data.accounts.iter().find(|account| account.id == id).ok_or_else(|| "Account was not found".to_string())?;
        Ok(LoginCredentials { username: account.username.clone(), password: account.password.clone() })
    }

    fn delete_account(&mut self, id: &str) -> Result<(), String> {
        let unlocked = self.require_unlocked()?;
        unlocked.last_activity = Instant::now();
        let previous = unlocked.data.accounts.len();
        unlocked.data.accounts.retain(|account| account.id != id);
        if unlocked.data.accounts.len() == previous { return Err("Account was not found".into()); }
        self.persist()
    }

    fn current_totp(&mut self, id: &str) -> Result<CurrentTotp, String> {
        let unlocked = self.require_unlocked()?;
        let account = unlocked.data.accounts.iter().find(|account| account.id == id).ok_or_else(|| "Account was not found".to_string())?;
        if account.totp_secret.is_empty() { return Err("This account has no TOTP secret".into()); }
        let now = SystemTime::now().duration_since(UNIX_EPOCH).unwrap_or_default().as_secs();
        totp(&account.totp_secret, now, &account.totp_algorithm, account.totp_digits, account.totp_period)
    }

    fn export_backup(&mut self, export_password: String) -> Result<String, String> {
        let export_password = Zeroizing::new(export_password);
        if export_password.chars().count() < 12 { return Err("Export password must contain at least 12 characters".into()); }
        let unlocked = self.require_unlocked()?;
        unlocked.last_activity = Instant::now();
        let mut salt = [0_u8; 16]; OsRng.fill_bytes(&mut salt);
        let key = derive_key(&export_password, &salt)?;
        let envelope = encrypt(&unlocked.data, &salt, &*key)?;
        serde_json::to_string(&envelope).map_err(|error| format!("Could not encode encrypted backup: {error}"))
    }

    fn create_recovery_backup(&mut self, recovery_code: String) -> Result<String, String> {
        let recovery_code = Zeroizing::new(recovery_code);
        if recovery_code.chars().count() < 16 { return Err("Recovery code must contain at least 16 characters".into()); }
        let unlocked = self.require_unlocked()?;
        unlocked.last_activity = Instant::now();
        let mut salt = [0_u8; 16]; OsRng.fill_bytes(&mut salt);
        let key = derive_key(&recovery_code, &salt)?;
        let envelope = encrypt(&unlocked.data, &salt, &*key)?;
        serde_json::to_string(&envelope).map_err(|error| format!("Could not encode recovery backup: {error}"))
    }

    fn import_backup(&mut self, backup: String, password: String) -> Result<(), String> {
        let backup = Zeroizing::new(backup);
        let password = Zeroizing::new(password);
        let envelope: Envelope = serde_json::from_str(&backup).map_err(|_| "Backup file is invalid".to_string())?;
        let (salt, key, data) = decrypt(&envelope, &password)?;
        self.unlocked = Some(UnlockedVault { key, salt, data, last_activity: Instant::now() });
        self.persist()
    }

    fn set_unlock_password(&mut self, password: String) -> Result<(), String> {
        let password = Zeroizing::new(password);
        if password.chars().count() < 12 { return Err("Vault password must contain at least 12 characters".into()); }
        let mut salt = [0_u8; 16]; OsRng.fill_bytes(&mut salt);
        let key = derive_key(&password, &salt)?;
        let (previous_key, previous_salt) = {
            let unlocked = self.require_unlocked()?;
            let previous_key = std::mem::replace(&mut unlocked.key, key);
            let previous_salt = std::mem::replace(&mut unlocked.salt, salt);
            unlocked.last_activity = Instant::now();
            (previous_key, previous_salt)
        };
        if let Err(error) = self.persist() {
            if let Some(unlocked) = self.unlocked.as_mut() {
                unlocked.key = previous_key;
                unlocked.salt = previous_salt;
            }
            return Err(error);
        }
        Ok(())
    }

    fn require_unlocked(&mut self) -> Result<&mut UnlockedVault, String> {
        self.lock_if_expired();
        self.unlocked.as_mut().ok_or_else(|| "Vault is locked".to_string())
    }

    fn persist(&mut self) -> Result<(), String> {
        let unlocked = self.unlocked.as_ref().ok_or_else(|| "Vault is locked".to_string())?;
        let envelope = encrypt(&unlocked.data, &unlocked.salt, &*unlocked.key)?;
        self.write_envelope(&envelope)
    }

    fn write_envelope(&self, envelope: &Envelope) -> Result<(), String> {
        let parent = self.path.parent().ok_or_else(|| "Vault path is invalid".to_string())?;
        fs::create_dir_all(parent).map_err(|error| format!("Could not create vault directory: {error}"))?;
        let temporary = self.path.with_extension("enc.tmp");
        let serialized = serde_json::to_vec(envelope).map_err(|error| format!("Could not encode encrypted vault: {error}"))?;
        let mut options = OpenOptions::new();
        options.write(true).create(true).truncate(true);
        #[cfg(unix)] { use std::os::unix::fs::OpenOptionsExt; options.mode(0o600); }
        let mut file = options.open(temporary).map_err(|error| format!("Could not create vault file: {error}"))?;
        file.write_all(&serialized).map_err(|error| format!("Could not write vault file: {error}"))?;
        file.sync_all().map_err(|error| format!("Could not sync vault file: {error}"))?;
        fs::rename(self.path.with_extension("enc.tmp"), &self.path).map_err(|error| format!("Could not replace vault file: {error}"))?;
        Ok(())
    }
}

fn canonical_type(value: &str) -> Result<&'static str, String> {
    match value.trim().to_ascii_lowercase().as_str() {
        "google" => Ok("Google"), "facebook" => Ok("Facebook"), "instagram" => Ok("Instagram"), "threads" => Ok("Threads"),
        "steam" => Ok("Steam"), "epic" => Ok("Epic"), "gog" => Ok("GOG"), "ubisoft" => Ok("Ubisoft"), "ea" => Ok("EA"),
        "riot" => Ok("Riot"), "xbox" => Ok("Xbox"), "playstation" => Ok("PlayStation"), "nintendo" => Ok("Nintendo"),
        "discord" => Ok("Discord"), "github" => Ok("GitHub"), "microsoft" => Ok("Microsoft"),
        "prime gaming" => Ok("Prime Gaming"), "spotify" => Ok("Spotify"), "custom" => Ok("Custom"),
        _ => Err("Unsupported account template".into()),
    }
}

fn secret_from_input(input: &str) -> Result<String, String> {
    let candidate = if input.trim().to_ascii_lowercase().starts_with("otpauth://") {
        let uri = url::Url::parse(input.trim()).map_err(|_| "Invalid otpauth URI".to_string())?;
        if uri.scheme() != "otpauth" || !uri.host_str().unwrap_or_default().eq_ignore_ascii_case("totp") {
            return Err("Only TOTP enrollment URIs are supported".into());
        }
        Zeroizing::new(uri.query_pairs().find(|(key, _)| key.eq_ignore_ascii_case("secret"))
            .map(|(_, value)| value.into_owned()).ok_or_else(|| "The otpauth URI has no secret".to_string())?)
    } else { Zeroizing::new(input.to_string()) };
    let normalized = Zeroizing::new(candidate.chars().filter(|ch| !ch.is_whitespace() && *ch != '-')
        .map(|ch| ch.to_ascii_uppercase()).filter(|ch| *ch != '=').collect::<String>());
    let mut decoded = BASE32_NOPAD.decode(normalized.as_bytes()).map_err(|_| "TOTP secret must be valid Base32".to_string())?;
    if decoded.len() < 10 { decoded.zeroize(); return Err("TOTP secret is too short".into()); }
    decoded.zeroize();
    Ok(normalized.to_string())
}

fn totp(secret: &str, timestamp: u64, algorithm: &str, digits: u32, period: u64) -> Result<CurrentTotp, String> {
    if !(6..=8).contains(&digits) || period == 0 { return Err("Authenticator settings are invalid".into()); }
    let mut key = BASE32_NOPAD.decode(secret.as_bytes()).map_err(|_| "Stored TOTP key is invalid".to_string())?;
    let counter = timestamp / period;
    let mut digest = match algorithm.to_ascii_uppercase().as_str() {
        "SHA1" => hotp::<HmacSha1>(&key, counter)?,
        "SHA256" => hotp::<HmacSha256>(&key, counter)?,
        "SHA512" => hotp::<HmacSha512>(&key, counter)?,
        _ => { key.zeroize(); return Err("Authenticator settings are invalid".into()); }
    };
    let offset = (digest[digest.len() - 1] & 0x0f) as usize;
    let number = (u64::from(digest[offset] & 0x7f) << 24) | (u64::from(digest[offset + 1]) << 16)
        | (u64::from(digest[offset + 2]) << 8) | u64::from(digest[offset + 3]);
    let code = number % 10_u64.pow(digits);
    digest.zeroize();
    key.zeroize();
    Ok(CurrentTotp { code: format!("{code:0width$}", width = digits as usize), seconds_left: period - timestamp % period })
}

fn hotp<M: Mac + hmac::digest::KeyInit>(key: &[u8], counter: u64) -> Result<Vec<u8>, String> {
    let mut mac = <M as Mac>::new_from_slice(key).map_err(|_| "Invalid TOTP key".to_string())?;
    mac.update(&counter.to_be_bytes());
    Ok(mac.finalize().into_bytes().to_vec())
}

fn derive_key(password: &str, salt: &[u8; 16]) -> Result<Zeroizing<[u8; 32]>, String> {
    let params = Params::new(64 * 1024, 3, 1, Some(32)).map_err(|error| error.to_string())?;
    let argon = Argon2::new(Algorithm::Argon2id, Version::V0x13, params);
    let mut key = Zeroizing::new([0_u8; 32]);
    argon.hash_password_into(password.as_bytes(), salt, key.as_mut()).map_err(|error| error.to_string())?;
    Ok(key)
}

fn encrypt(data: &VaultData, salt: &[u8; 16], key: &[u8; 32]) -> Result<Envelope, String> {
    let mut plaintext = Zeroizing::new(serde_json::to_vec(data).map_err(|error| error.to_string())?);
    let cipher = XChaCha20Poly1305::new_from_slice(key).map_err(|_| "Could not initialize encryption".to_string())?;
    let mut nonce = [0_u8; 24]; OsRng.fill_bytes(&mut nonce);
    let ciphertext = cipher.encrypt(XNonce::from_slice(&nonce), Payload { msg: &plaintext, aad: AAD })
        .map_err(|_| "Could not encrypt vault".to_string())?;
    plaintext.zeroize();
    Ok(Envelope { version: FORMAT_VERSION, salt: STANDARD.encode(salt), nonce: STANDARD.encode(nonce), ciphertext: STANDARD.encode(ciphertext) })
}

fn decrypt(envelope: &Envelope, password: &str) -> Result<([u8; 16], Zeroizing<[u8; 32]>, VaultData), String> {
    if envelope.version != FORMAT_VERSION { return Err("Unsupported vault format".into()); }
    let salt = STANDARD.decode(envelope.salt.as_bytes()).map_err(|_| "Vault salt is invalid".to_string())?;
    let nonce = STANDARD.decode(envelope.nonce.as_bytes()).map_err(|_| "Vault nonce is invalid".to_string())?;
    let ciphertext = STANDARD.decode(envelope.ciphertext.as_bytes()).map_err(|_| "Vault data is invalid".to_string())?;
    if salt.len() != 16 || nonce.len() != 24 { return Err("Vault file is invalid".into()); }
    let mut salt_array = [0_u8; 16]; salt_array.copy_from_slice(&salt);
    let key = derive_key(password, &salt_array)?;
    let cipher = XChaCha20Poly1305::new_from_slice(key.as_ref()).map_err(|_| "Could not initialize encryption".to_string())?;
    let payload = Payload { msg: &ciphertext, aad: AAD };
    let decrypted = cipher.decrypt(XNonce::from_slice(&nonce), payload)
        .or_else(|_| cipher.decrypt(XNonce::from_slice(&nonce), Payload { msg: &ciphertext, aad: LEGACY_AAD }))
        .map_err(|_| "Incorrect master password or damaged vault".to_string())?;
    let mut plaintext = Zeroizing::new(decrypted);
    let data: VaultData = serde_json::from_slice(&plaintext).map_err(|_| "Incorrect master password or damaged vault".to_string())?;
    plaintext.zeroize();
    if data.version != FORMAT_VERSION { return Err("Unsupported vault data version".into()); }
    Ok((salt_array, key, data))
}

fn json_ok<T: Serialize>(value: T) -> String { serde_json::json!({"ok": true, "data": value}).to_string() }
fn json_error(error: impl ToString) -> String { serde_json::json!({"ok": false, "error": error.to_string()}).to_string() }
fn with_vault<T: Serialize>(operation: impl FnOnce(&mut VaultManager) -> Result<T, String>) -> String {
    match global_vault().lock() {
        Ok(mut guard) => match guard.as_mut() { Some(vault) => match operation(vault) { Ok(value) => json_ok(value), Err(error) => json_error(error) }, None => json_error("Vault is not initialized") },
        Err(_) => json_error("Vault is unavailable"),
    }
}
fn read_string(env: &mut JNIEnv, input: JString) -> Result<String, String> {
    env.get_string(&input).map(|value| value.into()).map_err(|error| error.to_string())
}
fn output_string(env: &mut JNIEnv, value: impl AsRef<str>) -> jstring {
    env.new_string(value.as_ref()).map(|value| value.into_raw()).unwrap_or(std::ptr::null_mut())
}

#[no_mangle]
pub extern "system" fn Java_com_claimone_app_security_NativeVault_nativeInit(mut env: JNIEnv, _class: JClass, path: JString) -> jstring {
    let result = read_string(&mut env, path).map(|path| {
        let mut guard = global_vault().lock().map_err(|_| "Vault is unavailable".to_string())?;
        if guard.is_none() { *guard = Some(VaultManager::new(PathBuf::from(path))); }
        Ok::<(), String>(())
    });
    match result { Ok(Ok(())) => output_string(&mut env, json_ok(true)), Ok(Err(error)) | Err(error) => output_string(&mut env, json_error(error)) }
}

#[no_mangle]
pub extern "system" fn Java_com_claimone_app_security_NativeVault_nativeStatus(mut env: JNIEnv, _class: JClass) -> jstring {
    output_string(&mut env, with_vault(|vault| Ok(vault.status())))
}

#[no_mangle]
pub extern "system" fn Java_com_claimone_app_security_NativeVault_nativeCreate(mut env: JNIEnv, _class: JClass, password: JString) -> jstring {
    let result = read_string(&mut env, password).map(|password| with_vault(|vault| vault.create(password).map(|_| vault.status())));
    match result { Ok(value) => output_string(&mut env, value), Err(error) => output_string(&mut env, json_error(error)) }
}

#[no_mangle]
pub extern "system" fn Java_com_claimone_app_security_NativeVault_nativeUnlock(mut env: JNIEnv, _class: JClass, password: JString) -> jstring {
    let result = read_string(&mut env, password).map(|password| with_vault(|vault| vault.unlock(password).map(|_| vault.status())));
    match result { Ok(value) => output_string(&mut env, value), Err(error) => output_string(&mut env, json_error(error)) }
}

#[no_mangle]
pub extern "system" fn Java_com_claimone_app_security_NativeVault_nativeLock(mut env: JNIEnv, _class: JClass) -> jstring {
    output_string(&mut env, with_vault(|vault| { vault.lock(); Ok(true) }))
}

#[no_mangle]
pub extern "system" fn Java_com_claimone_app_security_NativeVault_nativeAutoLockExpired(mut env: JNIEnv, _class: JClass) -> jboolean {
    let expired = global_vault().lock().ok().and_then(|mut guard| guard.as_mut().map(VaultManager::lock_if_expired)).unwrap_or(false);
    if expired { 1 } else { 0 }
}

#[no_mangle]
pub extern "system" fn Java_com_claimone_app_security_NativeVault_nativeListAccounts(mut env: JNIEnv, _class: JClass) -> jstring {
    output_string(&mut env, with_vault(|vault| vault.list_accounts()))
}

#[no_mangle]
pub extern "system" fn Java_com_claimone_app_security_NativeVault_nativeLoginCredentials(mut env: JNIEnv, _class: JClass, id: JString) -> jstring {
    let result = read_string(&mut env, id).map(|id| with_vault(|vault| vault.login_credentials(&id)));
    match result { Ok(value) => output_string(&mut env, value), Err(error) => output_string(&mut env, json_error(error)) }
}

#[no_mangle]
pub extern "system" fn Java_com_claimone_app_security_NativeVault_nativeSaveAccount(mut env: JNIEnv, _class: JClass, account_json: JString) -> jstring {
    let result = read_string(&mut env, account_json).map(|account_json| with_vault(|vault| vault.save_account(account_json)));
    match result { Ok(value) => output_string(&mut env, value), Err(error) => output_string(&mut env, json_error(error)) }
}

#[no_mangle]
pub extern "system" fn Java_com_claimone_app_security_NativeVault_nativeDeleteAccount(mut env: JNIEnv, _class: JClass, id: JString) -> jstring {
    let result = read_string(&mut env, id).map(|id| with_vault(|vault| vault.delete_account(&id).map(|_| true)));
    match result { Ok(value) => output_string(&mut env, value), Err(error) => output_string(&mut env, json_error(error)) }
}

#[no_mangle]
pub extern "system" fn Java_com_claimone_app_security_NativeVault_nativeTotp(mut env: JNIEnv, _class: JClass, id: JString) -> jstring {
    let result = read_string(&mut env, id).map(|id| with_vault(|vault| vault.current_totp(&id)));
    match result { Ok(value) => output_string(&mut env, value), Err(error) => output_string(&mut env, json_error(error)) }
}

#[no_mangle]
pub extern "system" fn Java_com_claimone_app_security_NativeVault_nativeExportBackup(mut env: JNIEnv, _class: JClass, password: JString) -> jstring {
    let result = read_string(&mut env, password).map(|password| with_vault(|vault| vault.export_backup(password)));
    match result { Ok(value) => output_string(&mut env, value), Err(error) => output_string(&mut env, json_error(error)) }
}

#[no_mangle]
pub extern "system" fn Java_com_claimone_app_security_NativeVault_nativeCreateRecoveryBackup(mut env: JNIEnv, _class: JClass, code: JString) -> jstring {
    let result = read_string(&mut env, code).map(|code| with_vault(|vault| vault.create_recovery_backup(code)));
    match result { Ok(value) => output_string(&mut env, value), Err(error) => output_string(&mut env, json_error(error)) }
}

#[no_mangle]
pub extern "system" fn Java_com_claimone_app_security_NativeVault_nativeImportBackup(mut env: JNIEnv, _class: JClass, backup: JString, password: JString) -> jstring {
    let backup = read_string(&mut env, backup);
    let password = read_string(&mut env, password);
    match (backup, password) {
        (Ok(backup), Ok(password)) => output_string(&mut env, with_vault(|vault| vault.import_backup(backup, password).map(|_| vault.status()))),
        (Err(error), _) | (_, Err(error)) => output_string(&mut env, json_error(error)),
    }
}

#[no_mangle]
pub extern "system" fn Java_com_claimone_app_security_NativeVault_nativeSetUnlockPassword(mut env: JNIEnv, _class: JClass, password: JString) -> jstring {
    let result = read_string(&mut env, password).map(|password| with_vault(|vault| vault.set_unlock_password(password).map(|_| vault.status())));
    match result { Ok(value) => output_string(&mut env, value), Err(error) => output_string(&mut env, json_error(error)) }
}

#[derive(Serialize)]
struct NotificationCandidate {
    id: String,
    kind: String,
    title: String,
    platform: String,
    claim_url: String,
    deep_link: String,
    score: i32,
}

fn parse_worth(value: &serde_json::Value) -> f64 {
    let raw = value.as_str().unwrap_or_default();
    let numeric: String = raw.chars().filter(|ch| ch.is_ascii_digit() || *ch == '.').collect();
    numeric.parse::<f64>().unwrap_or(0.0)
}

fn notification_candidates(input: &str) -> Result<Vec<NotificationCandidate>, String> {
    let root: serde_json::Value = serde_json::from_str(input).map_err(|_| "Notification data is invalid".to_string())?;
    let giveaways = root.get("giveaways").and_then(|v| v.as_array()).ok_or_else(|| "Giveaways are missing".to_string())?;
    let wishlist: Vec<String> = root.get("wishlist").and_then(|v| v.as_array()).into_iter().flatten()
        .filter_map(|v| v.as_str().map(|s| s.to_lowercase())).collect();
    let claimed: Vec<String> = root.get("claimedIds").and_then(|v| v.as_array()).into_iter().flatten()
        .filter_map(|v| v.as_str().map(str::to_string)).collect();
    let known: Vec<String> = root.get("knownIds").and_then(|v| v.as_array()).into_iter().flatten()
        .filter_map(|v| v.as_str().map(str::to_string)).collect();
    let enabled_types = root.get("enabledTypes").cloned().unwrap_or_else(|| serde_json::json!({}));
    let enabled_platforms: Vec<String> = root.get("enabledPlatforms").and_then(|v| v.as_array()).into_iter().flatten()
        .filter_map(|v| v.as_str().map(|s| s.to_lowercase())).collect();
    let now = chrono::Utc::now();
    let mut result: Vec<NotificationCandidate> = Vec::new();
    for item in giveaways {
        let id = item.get("id").map(|v| v.to_string().trim_matches('"').to_string()).unwrap_or_default();
        if id.is_empty() || claimed.iter().any(|value| value == &id) { continue; }
        let title = item.get("title").and_then(|v| v.as_str()).unwrap_or_default();
        let platform = item.get("platforms").and_then(|v| v.as_str()).unwrap_or_default();
        let platform_lower = platform.to_lowercase();
        if !enabled_platforms.is_empty() && !enabled_platforms.iter().any(|enabled| platform_lower.contains(enabled)) { continue; }
        let worth = parse_worth(item.get("worth").unwrap_or(&serde_json::Value::Null));
        let end = item.get("end_date").and_then(|v| v.as_str()).and_then(|raw| {
            chrono::NaiveDateTime::parse_from_str(raw, "%Y-%m-%d %H:%M:%S").ok().map(|d| d.and_utc())
                .or_else(|| chrono::DateTime::parse_from_rfc3339(raw).ok().map(|d| d.with_timezone(&chrono::Utc)))
        });
        let hours_left = end.map(|date| (date - now).num_minutes() as f64 / 60.0).unwrap_or(f64::INFINITY);
        let matches_wishlist = wishlist.iter().any(|keyword| !keyword.is_empty() && title.to_lowercase().contains(keyword));
        let known_before = known.iter().any(|value| value == &id);
        let mut candidates: Vec<(&str, i32)> = Vec::new();
        if !known_before && worth >= 10.0 { candidates.push(("new_big_free", (worth.min(100.0) as i32) + 10)); }
        if hours_left > 0.0 && hours_left <= 24.0 { candidates.push(("ending_soon", (25.0 - hours_left).max(1.0) as i32 + if hours_left < 6.0 { 100 } else { 0 })); }
        if matches_wishlist { candidates.push(("wishlist_free", 70 + worth.min(30.0) as i32)); }
        candidates.sort_by(|a, b| b.1.cmp(&a.1));
        if let Some((kind, score)) = candidates.into_iter().find(|(kind, _)| enabled_types.get(*kind).and_then(|v| v.as_bool()).unwrap_or(true)) {
            if !result.iter().any(|candidate| candidate.id == id) {
                result.push(NotificationCandidate {
                    id: id.clone(), kind: kind.to_string(), title: title.to_string(), platform: platform.to_string(),
                    claim_url: item.get("open_giveaway_url").and_then(|v| v.as_str()).or_else(|| item.get("gamerpower_url").and_then(|v| v.as_str())).unwrap_or_default().to_string(),
                    deep_link: format!("claimone://giveaway/{id}"), score,
                });
            }
        }
    }
    result.sort_by(|a, b| b.score.cmp(&a.score));
    Ok(result)
}

#[no_mangle]
pub extern "system" fn Java_com_claimone_app_security_NativeVault_nativeScoreNotifications(mut env: JNIEnv, _class: JClass, input: JString) -> jstring {
    let result = read_string(&mut env, input).map(|input| with_vault(|_| notification_candidates(&input)));
    match result { Ok(value) => output_string(&mut env, value), Err(error) => output_string(&mut env, json_error(error)) }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn rfc6238_known_vector_sha1() {
        let secret = "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ";
        let mut key = BASE32_NOPAD.decode(secret.as_bytes()).unwrap();
        let mut mac = <HmacSha1 as Mac>::new_from_slice(&key).unwrap();
        mac.update(&(59_u64 / 30).to_be_bytes());
        let mut digest = mac.finalize().into_bytes();
        let offset = (digest[digest.len() - 1] & 0x0f) as usize;
        let number = (u32::from(digest[offset] & 0x7f) << 24) | (u32::from(digest[offset + 1]) << 16)
            | (u32::from(digest[offset + 2]) << 8) | u32::from(digest[offset + 3]);
        assert_eq!(format!("{:08}", number % 100_000_000), "94287082");
        digest.iter_mut().for_each(|byte| *byte = 0);
        key.zeroize();
    }

    #[test]
    fn rfc6238_known_totp_vector_sha1() {
        let secret = "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ";
        let result = totp(secret, 59, "SHA1", 8, 30).unwrap();
        assert_eq!(result.code, "94287082");
        assert_eq!(result.seconds_left, 1);
    }

    #[test]
    fn notification_scoring_filters_claimed_platform_and_deduplicates_ids() {
        let input = serde_json::json!({
            "giveaways": [
                {"id": "1", "title": "Wishlist Deluxe", "worth": "$25", "platforms": "Epic Games", "end_date": "N/A", "open_giveaway_url": "https://example.test/claim"},
                {"id": "1", "title": "Wishlist Deluxe duplicate", "worth": "$25", "platforms": "Epic Games", "end_date": "N/A"},
                {"id": "2", "title": "Claimed", "worth": "$99", "platforms": "Epic Games", "end_date": "N/A"},
                {"id": "3", "title": "Wrong platform", "worth": "$99", "platforms": "Steam", "end_date": "N/A"}
            ],
            "wishlist": ["deluxe"],
            "claimedIds": ["2"],
            "knownIds": ["1"],
            "enabledPlatforms": ["epic"],
            "enabledTypes": {"new_big_free": true, "wishlist_free": true}
        }).to_string();
        let result = notification_candidates(&input).unwrap();
        assert_eq!(result.len(), 1);
        assert_eq!(result[0].id, "1");
        assert_eq!(result[0].kind, "wishlist_free");
    }

    #[test]
    fn exported_backup_uses_a_separate_password() {
        let path = std::env::temp_dir().join(format!("claimone-export-{}.enc", uuid::Uuid::new_v4()));
        let mut vault = VaultManager::new(path.clone());
        vault.create("vault-master-test-password".into()).unwrap();
        let exported = vault.export_backup("separate-export-test-password".into()).unwrap();
        let envelope: Envelope = serde_json::from_str(&exported).unwrap();
        assert!(decrypt(&envelope, "separate-export-test-password").is_ok());
        assert!(decrypt(&envelope, "vault-master-test-password").is_err());
        assert!(vault.export_backup("short".into()).is_err());
        vault.lock();
        let _ = fs::remove_file(path);
    }

    #[test]
    fn set_unlock_password_rekeys_the_local_vault() {
        let path = std::env::temp_dir().join(format!("claimone-rekey-{}.enc", uuid::Uuid::new_v4()));
        let mut vault = VaultManager::new(path.clone());
        vault.create("first-test-password".into()).unwrap();
        vault.set_unlock_password("replacement-test-password".into()).unwrap();
        vault.lock();
        assert!(vault.unlock("first-test-password".into()).is_err());
        vault.unlock("replacement-test-password".into()).unwrap();
        vault.lock();
        let _ = fs::remove_file(path);
    }

    #[test]
    fn vault_roundtrip_and_wrong_password() {
        let path = std::env::temp_dir().join(format!("claimone-core-{}.enc", uuid::Uuid::new_v4()));
        let mut vault = VaultManager::new(path.clone());
        let test_password = "unit-test-only-password-not-a-real-secret";
        vault.create(test_password.into()).unwrap();
        vault.lock();
        assert!(vault.unlock("wrong-unit-test-password".into()).is_err());
        vault.unlock(test_password.into()).unwrap();
        assert!(vault.list_accounts().unwrap().is_empty());
        vault.lock();
        let _ = fs::remove_file(path);
    }
}
