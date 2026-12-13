package chat.simplex.common.platform

object AgeNative {
  init {
    System.loadLibrary("age_native")
  }

  external fun encryptBytes(passphrase: ByteArray, plaintext: ByteArray): ByteArray

  external fun decryptBytes(passphrase: ByteArray, ciphertext: ByteArray): ByteArray

  external fun encryptFile(passphrase: ByteArray, sourcePath: String, destinationPath: String)

  external fun decryptFile(passphrase: ByteArray, sourcePath: String, destinationPath: String)
}
