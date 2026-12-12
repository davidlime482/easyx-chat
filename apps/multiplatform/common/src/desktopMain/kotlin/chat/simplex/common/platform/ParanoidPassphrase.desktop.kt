package chat.simplex.common.platform

actual fun generateSecureWordPassphrase(words: List<String>, count: Int): String =
  throw UnsupportedOperationException("Super paranoid security is available on Android only")
