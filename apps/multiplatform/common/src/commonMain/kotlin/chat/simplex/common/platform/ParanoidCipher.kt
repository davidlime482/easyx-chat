package chat.simplex.common.platform

expect suspend fun ageEncrypt(passphrase: String, plaintext: String): String

expect suspend fun ageDecrypt(passphrase: String, ciphertext: String): String

expect fun generateSecureWordPassphrase(words: List<String>, count: Int): String

expect fun generateSecureRandomId(): String

expect suspend fun ageEncryptFile(passphrase: String, sourcePath: String, destinationPath: String)

expect fun ageDecryptFile(passphrase: String, sourcePath: String, destinationPath: String)
