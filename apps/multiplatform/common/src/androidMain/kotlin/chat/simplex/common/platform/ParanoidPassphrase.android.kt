package chat.simplex.common.platform

import java.security.SecureRandom

actual fun generateSecureWordPassphrase(words: List<String>, count: Int): String {
  require(words.size == 2048) { "Expected the complete BIP-39 English word list" }
  require(count > 0) { "Passphrase word count must be positive" }
  val random = SecureRandom()
  return List(count) { words[random.nextInt(words.size)] }.joinToString(" ")
}
