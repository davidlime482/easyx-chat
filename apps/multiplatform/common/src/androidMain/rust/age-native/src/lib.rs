use std::collections::HashSet;
use std::fs::{self, File};
use std::io::{self, BufReader, BufWriter, Cursor, Read, Write};
use std::path::Path;

use age::secrecy::{ExposeSecret, SecretString};
use age::{DecryptError, Decryptor, EncryptError, Encryptor};
use age_core::format::{FileKey, Stanza, FILE_KEY_BYTES};
use age_core::primitives::{aead_decrypt, aead_encrypt};
use base64::engine::general_purpose::STANDARD_NO_PAD;
use base64::Engine;
use jni::objects::{JByteArray, JObject, JString};
use jni::sys::jbyteArray;
use jni::JNIEnv;
use rand::rngs::OsRng;
use rand::RngCore;
use scrypt::{scrypt, Params};
use zeroize::{Zeroize, Zeroizing};

const SCRYPT_WORK_FACTOR: u8 = 15;
const MAX_SCRYPT_WORK_FACTOR: u8 = SCRYPT_WORK_FACTOR;
const SCRYPT_SALT_LABEL: &[u8] = b"age-encryption.org/v1/scrypt";
const SCRYPT_SALT_SIZE: usize = 16;
const SCRYPT_KEY_SIZE: usize = 32;

// Keep Kage's age parameters while using Rust-owned allocations and avoiding age's
// per-call work-factor calibration.
struct AppScryptRecipient {
    passphrase: SecretString,
}

impl age::Recipient for AppScryptRecipient {
    fn wrap_file_key(
        &self,
        file_key: &FileKey,
    ) -> Result<(Vec<Stanza>, HashSet<String>), EncryptError> {
        let mut salt = [0; SCRYPT_SALT_SIZE];
        OsRng.fill_bytes(&mut salt);

        let mut full_salt = Vec::with_capacity(SCRYPT_SALT_LABEL.len() + salt.len());
        full_salt.extend_from_slice(SCRYPT_SALT_LABEL);
        full_salt.extend_from_slice(&salt);

        let params = Params::new(SCRYPT_WORK_FACTOR, 8, 1, SCRYPT_KEY_SIZE)
            .expect("fixed scrypt work parameters are valid");
        let mut wrapping_key = Zeroizing::new([0; SCRYPT_KEY_SIZE]);
        scrypt(
            self.passphrase.expose_secret().as_bytes(),
            &full_salt,
            &params,
            &mut *wrapping_key,
        )
        .expect("fixed scrypt work parameters are valid");
        let body = aead_encrypt(&wrapping_key, file_key.expose_secret());

        let mut label = [0; SCRYPT_SALT_SIZE];
        OsRng.fill_bytes(&mut label);
        let labels = [STANDARD_NO_PAD.encode(label)].into_iter().collect();

        Ok((
            vec![Stanza {
                tag: "scrypt".to_owned(),
                args: vec![STANDARD_NO_PAD.encode(salt), SCRYPT_WORK_FACTOR.to_string()],
                body,
            }],
            labels,
        ))
    }
}

struct AppScryptIdentity {
    passphrase: SecretString,
}

impl age::Identity for AppScryptIdentity {
    fn unwrap_stanza(&self, stanza: &Stanza) -> Option<Result<FileKey, DecryptError>> {
        if stanza.tag != "scrypt" {
            return None;
        }

        let result = (|| {
            if stanza.args.len() != 2 {
                return Err(DecryptError::InvalidHeader);
            }
            if stanza.body.len() != FILE_KEY_BYTES + 16 {
                return Err(DecryptError::InvalidHeader);
            }
            let salt = STANDARD_NO_PAD
                .decode(&stanza.args[0])
                .map_err(|_| DecryptError::InvalidHeader)?;
            if salt.len() != SCRYPT_SALT_SIZE {
                return Err(DecryptError::InvalidHeader);
            }
            let work_factor = stanza.args[1]
                .parse::<u8>()
                .map_err(|_| DecryptError::InvalidHeader)?;
            if !(1..=MAX_SCRYPT_WORK_FACTOR).contains(&work_factor) {
                return Err(DecryptError::ExcessiveWork {
                    required: work_factor,
                    target: SCRYPT_WORK_FACTOR,
                });
            }

            let mut full_salt = Vec::with_capacity(SCRYPT_SALT_LABEL.len() + salt.len());
            full_salt.extend_from_slice(SCRYPT_SALT_LABEL);
            full_salt.extend_from_slice(&salt);

            let params = Params::new(work_factor, 8, 1, SCRYPT_KEY_SIZE)
                .map_err(|_| DecryptError::InvalidHeader)?;
            let mut wrapping_key = Zeroizing::new([0; SCRYPT_KEY_SIZE]);
            scrypt(
                self.passphrase.expose_secret().as_bytes(),
                &full_salt,
                &params,
                &mut *wrapping_key,
            )
            .map_err(|_| DecryptError::ExcessiveWork {
                required: work_factor,
                target: SCRYPT_WORK_FACTOR,
            })?;
            let mut plaintext = aead_decrypt(&wrapping_key, FILE_KEY_BYTES, &stanza.body)
                .map_err(|_| DecryptError::DecryptionFailed)?;
            let file_key = FileKey::init_with_mut(|file_key| {
                file_key.copy_from_slice(&plaintext);
                plaintext.zeroize();
            });
            Ok(file_key)
        })();

        Some(result)
    }
}

fn secret_string(passphrase: Vec<u8>) -> Result<SecretString, String> {
    let passphrase =
        String::from_utf8(passphrase).map_err(|_| "Passphrase is not valid UTF-8".to_owned())?;
    Ok(SecretString::from(passphrase))
}

fn encrypt<R: Read, W: Write>(
    passphrase: SecretString,
    mut input: R,
    output: W,
) -> Result<(), String> {
    let recipient = AppScryptRecipient { passphrase };
    let encryptor = Encryptor::with_recipients(std::iter::once(&recipient as &dyn age::Recipient))
        .map_err(|error| error.to_string())?;
    let mut writer = encryptor
        .wrap_output(output)
        .map_err(|error| error.to_string())?;
    io::copy(&mut input, &mut writer).map_err(|error| error.to_string())?;
    writer.finish().map_err(|error| error.to_string())?;
    Ok(())
}

fn decrypt<R: Read, W: Write>(
    passphrase: SecretString,
    input: R,
    mut output: W,
) -> Result<(), String> {
    let identity = AppScryptIdentity { passphrase };
    let decryptor = Decryptor::new(BufReader::new(input)).map_err(|error| error.to_string())?;
    let mut reader = decryptor
        .decrypt(std::iter::once(&identity as &dyn age::Identity))
        .map_err(|error| error.to_string())?;
    io::copy(&mut reader, &mut output).map_err(|error| error.to_string())?;
    output.flush().map_err(|error| error.to_string())?;
    Ok(())
}

fn bytes(env: &mut JNIEnv<'_>, value: JByteArray<'_>) -> Result<Vec<u8>, String> {
    env.convert_byte_array(value)
        .map_err(|error| error.to_string())
}

fn string(env: &mut JNIEnv<'_>, value: JString<'_>) -> Result<String, String> {
    env.get_string(&value)
        .map(|value| value.into())
        .map_err(|error| error.to_string())
}

fn throw_io_exception(env: &mut JNIEnv<'_>, error: &str) {
    let _ = env.throw_new("java/io/IOException", error);
}

fn byte_array_result(env: &mut JNIEnv<'_>, result: Result<Vec<u8>, String>) -> jbyteArray {
    match result {
        Ok(bytes) => {
            let bytes = Zeroizing::new(bytes);
            match env.byte_array_from_slice(bytes.as_slice()) {
                Ok(array) => array.into_raw(),
                Err(error) => {
                    throw_io_exception(env, &error.to_string());
                    std::ptr::null_mut()
                }
            }
        }
        Err(error) => {
            throw_io_exception(env, &error);
            std::ptr::null_mut()
        }
    }
}

fn file_result(
    env: &mut JNIEnv<'_>,
    result: Result<(), String>,
    destination: &Path,
    output_created: bool,
) {
    if let Err(error) = result {
        let error = if output_created {
            match fs::remove_file(destination) {
                Ok(()) => error,
                Err(cleanup_error) => {
                    format!("{error}; failed to remove partial output: {cleanup_error}")
                }
            }
        } else {
            error
        };
        throw_io_exception(env, &error);
    }
}

#[no_mangle]
pub extern "system" fn Java_chat_simplex_common_platform_AgeNative_encryptBytes(
    mut env: JNIEnv<'_>,
    _this: JObject<'_>,
    passphrase: JByteArray<'_>,
    plaintext: JByteArray<'_>,
) -> jbyteArray {
    let result = (|| {
        let passphrase = secret_string(bytes(&mut env, passphrase)?)?;
        let plaintext = Zeroizing::new(bytes(&mut env, plaintext)?);
        let mut ciphertext = Vec::new();
        encrypt(
            passphrase,
            Cursor::new(plaintext.as_slice()),
            &mut ciphertext,
        )?;
        Ok(ciphertext)
    })();
    byte_array_result(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_chat_simplex_common_platform_AgeNative_decryptBytes(
    mut env: JNIEnv<'_>,
    _this: JObject<'_>,
    passphrase: JByteArray<'_>,
    ciphertext: JByteArray<'_>,
) -> jbyteArray {
    let result = (|| {
        let passphrase = secret_string(bytes(&mut env, passphrase)?)?;
        let ciphertext = bytes(&mut env, ciphertext)?;
        let mut plaintext = Vec::new();
        decrypt(passphrase, Cursor::new(ciphertext), &mut plaintext)?;
        Ok(plaintext)
    })();
    byte_array_result(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_chat_simplex_common_platform_AgeNative_encryptFile(
    mut env: JNIEnv<'_>,
    _this: JObject<'_>,
    passphrase: JByteArray<'_>,
    source_path: JString<'_>,
    destination_path: JString<'_>,
) {
    let destination = match string(&mut env, destination_path) {
        Ok(path) => path,
        Err(error) => {
            throw_io_exception(&mut env, &error);
            return;
        }
    };
    let mut output_created = false;
    let result = (|| {
        let passphrase = secret_string(bytes(&mut env, passphrase)?)?;
        let source =
            File::open(string(&mut env, source_path)?).map_err(|error| error.to_string())?;
        let destination_file = File::create(&destination).map_err(|error| error.to_string())?;
        output_created = true;
        encrypt(
            passphrase,
            BufReader::new(source),
            BufWriter::new(destination_file),
        )
    })();
    file_result(&mut env, result, Path::new(&destination), output_created);
}

#[no_mangle]
pub extern "system" fn Java_chat_simplex_common_platform_AgeNative_decryptFile(
    mut env: JNIEnv<'_>,
    _this: JObject<'_>,
    passphrase: JByteArray<'_>,
    source_path: JString<'_>,
    destination_path: JString<'_>,
) {
    let destination = match string(&mut env, destination_path) {
        Ok(path) => path,
        Err(error) => {
            throw_io_exception(&mut env, &error);
            return;
        }
    };
    let mut output_created = false;
    let result = (|| {
        let passphrase = secret_string(bytes(&mut env, passphrase)?)?;
        let source =
            File::open(string(&mut env, source_path)?).map_err(|error| error.to_string())?;
        let destination_file = File::create(&destination).map_err(|error| error.to_string())?;
        output_created = true;
        decrypt(
            passphrase,
            BufReader::new(source),
            BufWriter::new(destination_file),
        )
    })();
    file_result(&mut env, result, Path::new(&destination), output_created);
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::io::Read;

    #[test]
    fn app_scrypt_interoperates_with_age_library() {
        let plaintext = b"paranoid message envelope";
        let passphrase = "test passphrase";

        let mut ciphertext = Vec::new();
        encrypt(
            SecretString::from(passphrase.to_owned()),
            Cursor::new(plaintext),
            &mut ciphertext,
        )
        .unwrap();

        let mut identity = age::scrypt::Identity::new(SecretString::from(passphrase.to_owned()));
        identity.set_max_work_factor(SCRYPT_WORK_FACTOR);
        let decryptor = Decryptor::new(Cursor::new(&ciphertext)).unwrap();
        let mut age_reader = decryptor
            .decrypt(std::iter::once(&identity as &dyn age::Identity))
            .unwrap();
        let mut age_plaintext = Vec::new();
        age_reader.read_to_end(&mut age_plaintext).unwrap();
        assert_eq!(age_plaintext, plaintext);

        let mut recipient = age::scrypt::Recipient::new(SecretString::from(passphrase.to_owned()));
        recipient.set_work_factor(SCRYPT_WORK_FACTOR);
        let encryptor =
            Encryptor::with_recipients(std::iter::once(&recipient as &dyn age::Recipient)).unwrap();
        let mut age_ciphertext = Vec::new();
        let mut writer = encryptor.wrap_output(&mut age_ciphertext).unwrap();
        writer.write_all(plaintext).unwrap();
        writer.finish().unwrap();

        let mut decrypted = Vec::new();
        decrypt(
            SecretString::from(passphrase.to_owned()),
            Cursor::new(age_ciphertext),
            &mut decrypted,
        )
        .unwrap();
        assert_eq!(decrypted, plaintext);
    }
}
