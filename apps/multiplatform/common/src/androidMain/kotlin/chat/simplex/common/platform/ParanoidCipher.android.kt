package chat.simplex.common.platform

import android.util.Base64
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

actual suspend fun ageEncrypt(passphrase: String, plaintext: String): String = withContext(Dispatchers.IO) {
  val passphraseBytes = passphrase.toByteArray(Charsets.UTF_8)
  try {
    val plaintextBytes = plaintext.toByteArray(Charsets.UTF_8)
    try {
      Base64.encodeToString(AgeNative.encryptBytes(passphraseBytes, plaintextBytes), Base64.NO_WRAP)
    } finally {
      plaintextBytes.fill(0)
    }
  } finally {
    passphraseBytes.fill(0)
  }
}

actual suspend fun ageDecrypt(passphrase: String, ciphertext: String): String = withContext(Dispatchers.IO) {
  val passphraseBytes = passphrase.toByteArray(Charsets.UTF_8)
  try {
    val ciphertextBytes = Base64.decode(ciphertext, Base64.NO_WRAP)
    try {
      val plaintextBytes = AgeNative.decryptBytes(passphraseBytes, ciphertextBytes)
      try {
        plaintextBytes.toString(Charsets.UTF_8)
      } finally {
        plaintextBytes.fill(0)
      }
    } finally {
      ciphertextBytes.fill(0)
    }
  } finally {
    passphraseBytes.fill(0)
  }
}

actual fun generateSecureRandomId(): String = UUID.randomUUID().toString()

actual suspend fun ageEncryptFile(passphrase: String, sourcePath: String, destinationPath: String) = withContext(Dispatchers.IO) {
  val passphraseBytes = passphrase.toByteArray(Charsets.UTF_8)
  try {
    AgeNative.encryptFile(passphraseBytes, sourcePath, destinationPath)
  } finally {
    passphraseBytes.fill(0)
  }
}

actual fun ageDecryptFile(passphrase: String, sourcePath: String, destinationPath: String) {
  val passphraseBytes = passphrase.toByteArray(Charsets.UTF_8)
  try {
    AgeNative.decryptFile(passphraseBytes, sourcePath, destinationPath)
  } finally {
    passphraseBytes.fill(0)
  }
}
