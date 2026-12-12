package chat.simplex.common.platform

expect suspend fun kageEncrypt(passphrase: String, plaintext: String): String

expect suspend fun kageDecrypt(passphrase: String, ciphertext: String): String

expect fun generateSecureWordPassphrase(words: List<String>, count: Int): String

expect fun generateSecureRandomId(): String

expect suspend fun kageEncryptFile(passphrase: String, sourcePath: String, destinationPath: String)

expect fun kageDecryptFile(passphrase: String, sourcePath: String, destinationPath: String)
