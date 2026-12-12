package chat.simplex.common.platform

import android.util.Base64
import java.io.File
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.UUID
import kage.Age
import kage.crypto.scrypt.ScryptIdentity
import kage.crypto.scrypt.ScryptRecipient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val PARANOID_SCRYPT_WORK_FACTOR = 15

actual suspend fun kageEncrypt(passphrase: String, plaintext: String): String = withContext(Dispatchers.IO) {
  val output = ByteArrayOutputStream()
  Age.encryptStream(
    listOf(ScryptRecipient(passphrase.toByteArray(Charsets.UTF_8), PARANOID_SCRYPT_WORK_FACTOR)),
    ByteArrayInputStream(plaintext.toByteArray(Charsets.UTF_8)),
    output
  )
  Base64.encodeToString(output.toByteArray(), Base64.NO_WRAP)
}

actual suspend fun kageDecrypt(passphrase: String, ciphertext: String): String = withContext(Dispatchers.IO) {
  val output = ByteArrayOutputStream()
  Age.decryptStream(
    listOf(ScryptIdentity(passphrase.toByteArray(Charsets.UTF_8))),
    ByteArrayInputStream(Base64.decode(ciphertext, Base64.NO_WRAP)),
    output
  )
  output.toString(Charsets.UTF_8.name())
}

actual fun generateSecureRandomId(): String = UUID.randomUUID().toString()

actual suspend fun kageEncryptFile(passphrase: String, sourcePath: String, destinationPath: String) = withContext(Dispatchers.IO) {
  File(sourcePath).inputStream().use { input ->
    File(destinationPath).outputStream().use { output ->
      Age.encryptStream(
        listOf(ScryptRecipient(passphrase.toByteArray(Charsets.UTF_8), PARANOID_SCRYPT_WORK_FACTOR)),
        input,
        output
      )
    }
  }
}

actual fun kageDecryptFile(passphrase: String, sourcePath: String, destinationPath: String) {
  File(sourcePath).inputStream().use { input ->
    File(destinationPath).outputStream().use { output ->
      Age.decryptStream(
        listOf(ScryptIdentity(passphrase.toByteArray(Charsets.UTF_8))),
        input,
        output
      )
    }
  }
}
