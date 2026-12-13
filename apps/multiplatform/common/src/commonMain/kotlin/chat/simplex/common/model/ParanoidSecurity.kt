package chat.simplex.common.model

import chat.simplex.common.platform.*
import chat.simplex.common.views.helpers.toBase64StringForPassphrase
import chat.simplex.common.views.helpers.toByteArrayFromBase64ForPassphrase
import java.io.ByteArrayInputStream
import java.io.File
import java.util.Base64
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString

object ParanoidSecurityStrings {
  const val superParanoidSecurity = "Super paranoid security"
  const val description = "Add a separate age passphrase-encryption layer for this direct contact's messages, attachments, and call setup signaling. Both people must use the same passphrase and EasyX-compatible encryption. Share the QR code or passphrase offline; do not send it in this chat. Secure sends omit server-side reply links to avoid exposing quoted text."
  const val passphrase = "Shared passphrase"
  const val scanQr = "Scan passphrase QR code"
  const val save = "Save and enable encryption"
  const val enabled = "Encrypt messages for this contact"
  const val remove = "Remove shared passphrase"
  const val invalidPhrase = "Enter exactly 10 words from the supported word list."
  const val invalidQr = "This QR code is not a Super paranoid security passphrase."
  const val enabledStatus = "Additional encryption is enabled for this contact."
  const val disabledStatus = "Additional encryption is disabled for this contact."
  const val keyChangeTitle = "Change additional encryption key?"
  const val keyChangeWarning = "Removing or changing this passphrase means earlier messages and attachments encrypted with it can no longer be decrypted on this device. Keep a secure copy of the current passphrase if you need to read them later. Both people must use the new passphrase before sending protected content."
  const val replaceKey = "Replace passphrase"
  const val reactionRequiresEncryptedMessage = "Encrypted reactions are available only on messages sent after Super paranoid security was enabled."
  const val unencryptedWarning = "Warning: this message did not use the expected additional encryption."
  const val decryptionFailed = "Unable to decrypt this message with the saved passphrase. Check the shared passphrase; the encrypted content is shown unchanged."
  const val fileDecryptionFailed = "Unable to decrypt this attachment with the saved Super paranoid security passphrase."
  const val callSignalingDecryptionFailed = "Call setup data could not be encrypted or decrypted. Both devices must have Super paranoid security enabled with the same passphrase."
}

@Serializable
data class ParanoidSecurityConfig(
  val encryptedPassphrase: String,
  val initializationVector: String,
  val enabled: Boolean = true
)

object ParanoidSecurityStore {
  private const val KEY_ALIAS = "easyx-paranoid-security"

  private fun key(remoteHostId: Long?, contactId: Long): String =
    "${remoteHostId ?: 0}:${ChatModel.currentUser.value?.userId ?: 0}:$contactId"

  private fun configs(): MutableMap<String, ParanoidSecurityConfig> {
    val value = ChatController.appPrefs.paranoidSecurityContacts.get() ?: return mutableMapOf()
    return json.decodeFromString(value)
  }

  fun config(remoteHostId: Long?, contactId: Long): ParanoidSecurityConfig? =
    configs()[key(remoteHostId, contactId)]

  fun isEnabled(remoteHostId: Long?, contactId: Long): Boolean =
    config(remoteHostId, contactId)?.enabled == true

  fun passphrase(remoteHostId: Long?, contactId: Long): String? {
    val config = config(remoteHostId, contactId) ?: return null
    return checkNotNull(
      cryptor.decryptData(
        config.encryptedPassphrase.toByteArrayFromBase64ForPassphrase(),
        config.initializationVector.toByteArrayFromBase64ForPassphrase(),
        KEY_ALIAS
      )
    ) { "Unable to decrypt the stored Super paranoid security passphrase" }
  }

  fun save(remoteHostId: Long?, contactId: Long, passphrase: String) {
    val encrypted = cryptor.encryptText(passphrase, KEY_ALIAS)
    val configs = configs()
    configs[key(remoteHostId, contactId)] = ParanoidSecurityConfig(
      encryptedPassphrase = encrypted.first.toBase64StringForPassphrase(),
      initializationVector = encrypted.second.toBase64StringForPassphrase()
    )
    ChatController.appPrefs.paranoidSecurityContacts.set(json.encodeToString(configs))
  }

  fun setEnabled(remoteHostId: Long?, contactId: Long, enabled: Boolean) {
    val configs = configs()
    val config = configs[key(remoteHostId, contactId)] ?: return
    configs[key(remoteHostId, contactId)] = config.copy(enabled = enabled)
    ChatController.appPrefs.paranoidSecurityContacts.set(json.encodeToString(configs))
  }

  fun remove(remoteHostId: Long?, contactId: Long) {
    val configs = configs()
    configs.remove(key(remoteHostId, contactId))
    ChatController.appPrefs.paranoidSecurityContacts.set(json.encodeToString(configs))
  }
}

private const val PARANOID_MESSAGE_PREFIX = "EASYX-SP1:"
private const val PARANOID_REACTION_PREFIX = "EASYX-SP1-REACTION:"
private const val PARANOID_MEDIA_PREVIEW_MAX_DATA_SIZE = 8_000L

@Serializable
private data class ParanoidMessageEnvelope(
  val messageId: String,
  val recordType: String = "message",
  val content: String? = null,
  val fileName: String? = null,
  val targetMessageId: String? = null,
  val emoji: MREmojiChar? = null,
  val add: Boolean? = null
)

@Serializable
private data class ParanoidReactionEnvelope(
  val targetMessageId: String,
  val emoji: MREmojiChar,
  val add: Boolean
)

data class ParanoidReaction(
  val targetMessageId: String,
  val emoji: MREmojiChar,
  val add: Boolean
)

data class ParanoidEncryptedMessage(
  val messageContent: MsgContent,
  val fileSource: CryptoFile?,
  val messageId: String,
  val fileName: String?
)

data class ParanoidDecodedRecord(
  val recordId: String,
  val message: ParanoidEncryptedMessage? = null,
  val reaction: ParanoidReaction? = null
)

suspend fun encryptParanoidMessage(
  passphrase: String,
  messageContent: MsgContent,
  fileSource: CryptoFile?,
  messageId: String = generateSecureRandomId(),
  originalFileName: String? = null
): Pair<MsgContent, CryptoFile?> {
  val fileName = originalFileName ?: fileSource?.filePath?.substringAfterLast('/')
  val protectedContent = when (messageContent) {
    is MsgContent.MCImage -> messageContent.copyImageForParanoidSend()
    is MsgContent.MCVideo -> messageContent.copyImageForParanoidSend()
    else -> messageContent
  }
  val envelope = ParanoidMessageEnvelope(
    messageId = messageId,
    content = json.encodeToString(MsgContent.serializer(), protectedContent),
    fileName = fileName
  )
  val ciphertext = ageEncrypt(passphrase, json.encodeToString(envelope))
  val encryptedFile = fileSource?.let { encryptParanoidFile(passphrase, it) }
  return MsgContent.MCText(PARANOID_MESSAGE_PREFIX + ciphertext) to encryptedFile
}

private fun MsgContent.MCImage.copyImageForParanoidSend(): MsgContent.MCImage =
  MsgContent.MCImage(text, resizeParanoidMediaPreview(image))

private fun MsgContent.MCVideo.copyImageForParanoidSend(): MsgContent.MCVideo =
  MsgContent.MCVideo(text, resizeParanoidMediaPreview(image), duration)

private fun resizeParanoidMediaPreview(image: String): String {
  if (!image.startsWith("data:image/")) return image
  val base64Data = image.substringAfter("base64,", missingDelimiterValue = "")
  if (base64Data.isEmpty()) return image
  val bitmap = loadImageBitmap(ByteArrayInputStream(Base64.getDecoder().decode(base64Data)))
  return resizeImageToStrSize(bitmap, PARANOID_MEDIA_PREVIEW_MAX_DATA_SIZE)
}

suspend fun decryptParanoidRecord(
  messageContent: MsgContent,
  fileSource: CryptoFile?,
  passphrase: String
): ParanoidDecodedRecord? {
  val text = (messageContent as? MsgContent.MCText)?.text ?: return null
  if (!text.startsWith(PARANOID_MESSAGE_PREFIX)) return null
  val envelope = json.decodeFromString<ParanoidMessageEnvelope>(
    ageDecrypt(passphrase, text.removePrefix(PARANOID_MESSAGE_PREFIX))
  )
  return when (envelope.recordType) {
    "message" -> {
      val content = checkNotNull(envelope.content) { "Encrypted message has no content" }
      val originalContent = json.decodeFromString(MsgContent.serializer(), content)
      val reactionText = (originalContent as? MsgContent.MCText)?.text
      if (reactionText?.startsWith(PARANOID_REACTION_PREFIX) == true) {
        val reaction = json.decodeFromString<ParanoidReactionEnvelope>(
          reactionText.removePrefix(PARANOID_REACTION_PREFIX)
        )
        return ParanoidDecodedRecord(
          recordId = envelope.messageId,
          reaction = ParanoidReaction(reaction.targetMessageId, reaction.emoji, reaction.add)
        )
      }
      val originalFile = fileSource?.copy(paranoidOriginalFileName = envelope.fileName)
      ParanoidDecodedRecord(
        recordId = envelope.messageId,
        message = ParanoidEncryptedMessage(originalContent, originalFile, envelope.messageId, envelope.fileName)
      )
    }
    "reaction" -> {
      val targetId = checkNotNull(envelope.targetMessageId) { "Encrypted reaction has no target" }
      val emoji = checkNotNull(envelope.emoji) { "Encrypted reaction has no emoji" }
      val add = checkNotNull(envelope.add) { "Encrypted reaction has no action" }
      ParanoidDecodedRecord(
        recordId = envelope.messageId,
        reaction = ParanoidReaction(targetId, emoji, add)
      )
    }
    else -> error("Unknown encrypted record type: ${envelope.recordType}")
  }
}

suspend fun decryptParanoidChatItem(
  remoteHostId: Long?,
  chatInfo: ChatInfo,
  chatItem: ChatItem
): ChatItem {
  val direct = chatInfo as? ChatInfo.Direct ?: return chatItem
  val config = ParanoidSecurityStore.config(remoteHostId, direct.contact.contactId) ?: return chatItem
  val passphrase = ParanoidSecurityStore.passphrase(remoteHostId, direct.contact.contactId)
    ?: return chatItem
  val messageContent = chatItem.content.msgContent ?: return chatItem
  val incoming = chatItem.chatDir is CIDirection.DirectRcv
  val hasUnprotectedReaction = config.enabled && incoming && chatItem.reactions.isNotEmpty()
  val decoded = try {
    decryptParanoidRecord(messageContent, chatItem.file?.fileSource, passphrase)
  } catch (e: Exception) {
    Log.e(TAG, "Unable to decrypt additional message content: ${e.stackTraceToString()}")
    return chatItem.copy(paranoidDecryptionFailed = true)
  }
  if (decoded == null) {
    return chatItem.copy(
      paranoidEncryptionMissing = (config.enabled && incoming) || hasUnprotectedReaction
    )
  }
  decoded.reaction?.let {
    return chatItem.copy(
      paranoidMessageId = decoded.recordId,
      paranoidReaction = it,
      paranoidEncryptionMissing = hasUnprotectedReaction
    )
  }
  val message = checkNotNull(decoded.message)
  val content = when (chatItem.content) {
    is CIContent.SndMsgContent -> CIContent.SndMsgContent(message.messageContent)
    is CIContent.RcvMsgContent -> CIContent.RcvMsgContent(message.messageContent)
    else -> return chatItem
  }
  val file = chatItem.file?.copy(
    fileName = message.fileName ?: chatItem.file.fileName,
    fileSource = message.fileSource?.copy(
      paranoidSecurityContactId = direct.contact.contactId,
      paranoidSecurityRemoteHostId = remoteHostId,
      paranoidOriginalFileName = message.fileName
    )
  )
  return chatItem.copy(
    content = content,
    file = file,
    formattedText = null,
    markdownBlocks = null,
    paranoidMessageId = message.messageId,
    paranoidEncryptionMissing = hasUnprotectedReaction,
    paranoidDecryptionFailed = false
  )
}

suspend fun decryptParanoidChat(chat: Chat): Chat {
  if (chat.chatInfo !is ChatInfo.Direct) return chat
  val passphrase = ParanoidSecurityStore.passphrase(
    chat.remoteHostId,
    chat.chatInfo.contact.contactId
  ) ?: return chat
  val items = chat.chatItems.map {
    decryptParanoidChatItem(chat.remoteHostId, chat.chatInfo, it)
  }.toMutableList()
  items.filter { it.paranoidReaction != null }
    .sortedBy { it.meta.itemTs }
    .forEach { record ->
      val reaction = record.paranoidReaction ?: return@forEach
      val targetIndex = items.indexOfFirst { it.paranoidMessageId == reaction.targetMessageId }
      if (targetIndex >= 0) {
        items[targetIndex] = items[targetIndex].withParanoidReaction(reaction, record.chatDir.sent)
        ChatModel.chatsContext.markParanoidReactionApplied(record.paranoidMessageId ?: return@forEach)
        ChatModel.secondaryChatsContext.value?.markParanoidReactionApplied(record.paranoidMessageId ?: return@forEach)
      }
    }
  return chat.copy(chatItems = items.filterNot { it.paranoidReaction != null })
}

fun ChatItem.withParanoidReaction(reaction: ParanoidReaction, userReacted: Boolean): ChatItem {
  val msgReaction = MsgReaction.Emoji(reaction.emoji)
  val existing = reactions.firstOrNull { it.reaction.text == msgReaction.text }
  val updated = if (reaction.add) {
    if (existing == null) {
      reactions + CIReactionCount(msgReaction, userReacted = userReacted, totalReacted = 1)
    } else {
      reactions.map {
        if (it === existing || it.reaction.text == msgReaction.text) {
          CIReactionCount(
            msgReaction,
            userReacted = it.userReacted || userReacted,
            totalReacted = it.totalReacted + 1
          )
        } else it
      }
    }
  } else {
    reactions.mapNotNull {
      if (it.reaction.text != msgReaction.text) it
      else if (it.totalReacted <= 1) null
      else CIReactionCount(
        msgReaction,
        userReacted = it.userReacted && !userReacted,
        totalReacted = it.totalReacted - 1
      )
    }
  }
  return copy(reactions = updated)
}

suspend fun encryptParanoidReaction(
  targetMessageId: String,
  emoji: MREmojiChar,
  add: Boolean
): MsgContent {
  return MsgContent.MCText(
    PARANOID_REACTION_PREFIX + json.encodeToString(
      ParanoidReactionEnvelope(targetMessageId, emoji, add)
    )
  )
}

private suspend fun encryptParanoidFile(passphrase: String, source: CryptoFile): CryptoFile {
  val sourcePath = if (source.cryptoArgs != null) {
    checkNotNull(source.decryptedGetOrCreate()) {
      "Unable to decrypt the local attachment before additional encryption"
    }.toFile().absolutePath
  } else if (source.isAbsolutePath) {
    source.filePath
  } else {
    getAppFilePath(source.filePath)
  }
  val destination = File(tmpDir, "${generateSecureRandomId()}.age")
  destination.deleteOnExit()
  ChatModel.filesToDelete.add(destination)
  try {
    ageEncryptFile(passphrase, sourcePath, destination.absolutePath)
  } catch (e: Exception) {
    destination.delete()
    throw e
  }
  return CryptoFile(destination.absolutePath, null)
}
