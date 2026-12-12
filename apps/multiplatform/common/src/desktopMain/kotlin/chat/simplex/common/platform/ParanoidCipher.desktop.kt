package chat.simplex.common.platform

actual suspend fun kageEncrypt(passphrase: String, plaintext: String): String =
  throw UnsupportedOperationException("Super paranoid security is available on Android only")

actual suspend fun kageDecrypt(passphrase: String, ciphertext: String): String =
  throw UnsupportedOperationException("Super paranoid security is available on Android only")

actual fun generateSecureRandomId(): String =
  throw UnsupportedOperationException("Super paranoid security is available on Android only")

actual suspend fun kageEncryptFile(passphrase: String, sourcePath: String, destinationPath: String) {
  throw UnsupportedOperationException("Super paranoid security is available on Android only")
}

actual fun kageDecryptFile(passphrase: String, sourcePath: String, destinationPath: String) {
  throw UnsupportedOperationException("Super paranoid security is available on Android only")
}
