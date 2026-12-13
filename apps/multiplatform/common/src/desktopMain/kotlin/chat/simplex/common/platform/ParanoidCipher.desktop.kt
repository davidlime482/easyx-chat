package chat.simplex.common.platform

actual suspend fun ageEncrypt(passphrase: String, plaintext: String): String =
  throw UnsupportedOperationException("Super paranoid security is available on Android only")

actual suspend fun ageDecrypt(passphrase: String, ciphertext: String): String =
  throw UnsupportedOperationException("Super paranoid security is available on Android only")

actual fun generateSecureRandomId(): String =
  throw UnsupportedOperationException("Super paranoid security is available on Android only")

actual suspend fun ageEncryptFile(passphrase: String, sourcePath: String, destinationPath: String) {
  throw UnsupportedOperationException("Super paranoid security is available on Android only")
}

actual fun ageDecryptFile(passphrase: String, sourcePath: String, destinationPath: String) {
  throw UnsupportedOperationException("Super paranoid security is available on Android only")
}
