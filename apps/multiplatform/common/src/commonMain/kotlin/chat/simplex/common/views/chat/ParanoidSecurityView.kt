package chat.simplex.common.views.chat

import SectionBottomSpacer
import SectionDividerSpaced
import androidx.compose.foundation.layout.*
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import chat.simplex.common.model.ParanoidSecurityStore
import chat.simplex.common.model.ParanoidSecurityStrings
import chat.simplex.common.model.ParanoidWordlist
import chat.simplex.common.platform.Log
import chat.simplex.common.platform.TAG
import chat.simplex.common.platform.generateSecureWordPassphrase
import chat.simplex.common.platform.ColumnWithScrollBar
import chat.simplex.common.ui.theme.DEFAULT_PADDING
import chat.simplex.common.views.helpers.*
import chat.simplex.common.views.newchat.QRCode
import chat.simplex.common.views.newchat.QRCodeScanner
import chat.simplex.res.MR
import dev.icerock.moko.resources.compose.stringResource
import kotlinx.coroutines.channels.Channel

private const val PARANOID_QR_PREFIX = "easyx-paranoid-v1:"
private const val PARANOID_PASSPHRASE_WORD_COUNT = 10

@Composable
fun ParanoidSecurityView(contactId: Long, remoteHostId: Long?, close: () -> Unit) {
  val config = remember(contactId, remoteHostId) {
    ParanoidSecurityStore.config(remoteHostId, contactId)
  }
  var passphrase by remember(contactId, remoteHostId) {
    mutableStateOf(
      config?.let { ParanoidSecurityStore.passphrase(remoteHostId, contactId) }
        ?: generateSecureWordPassphrase(ParanoidWordlist.words, PARANOID_PASSPHRASE_WORD_COUNT)
    )
  }
  var enabled by rememberSaveable(contactId, remoteHostId) { mutableStateOf(config?.enabled ?: false) }
  var hasConfig by rememberSaveable(contactId, remoteHostId) { mutableStateOf(config != null) }
  val scannedPassphrases = remember(contactId, remoteHostId) { Channel<String>(Channel.CONFLATED) }

  LaunchedEffect(contactId, remoteHostId, scannedPassphrases) {
    for (scannedPassphrase in scannedPassphrases) {
      passphrase = scannedPassphrase
    }
  }
  DisposableEffect(scannedPassphrases) {
    onDispose { scannedPassphrases.close() }
  }

  ModalView(close = close, cardScreen = true) {
    ColumnWithScrollBar(Modifier.fillMaxWidth()) {
      AppBarTitle(ParanoidSecurityStrings.superParanoidSecurity)
      Text(
        ParanoidSecurityStrings.description,
        Modifier.padding(horizontal = DEFAULT_PADDING, vertical = DEFAULT_PADDING / 2)
      )
      Text(
        if (enabled) ParanoidSecurityStrings.enabledStatus else ParanoidSecurityStrings.disabledStatus,
        Modifier.padding(horizontal = DEFAULT_PADDING, vertical = DEFAULT_PADDING / 2),
        color = if (enabled) MaterialTheme.colors.primary else MaterialTheme.colors.onSurface
      )
      OutlinedTextField(
        value = passphrase,
        onValueChange = { passphrase = it.lowercase() },
        label = { Text(ParanoidSecurityStrings.passphrase) },
        modifier = Modifier.fillMaxWidth().padding(horizontal = DEFAULT_PADDING),
        minLines = 2,
      )
      QRCode(
        connReq = PARANOID_QR_PREFIX + passphrase.trim().split(Regex("\\s+")).joinToString(" "),
        withLogo = false,
      )
      Row(
        Modifier.fillMaxWidth().padding(horizontal = DEFAULT_PADDING),
        horizontalArrangement = Arrangement.Center
      ) {
        Button(onClick = {
          ModalManager.end.showModalCloseable(showClose = true, cardScreen = true) { closeScanner ->
            ColumnWithScrollBar {
              AppBarTitle(ParanoidSecurityStrings.scanQr)
              QRCodeScanner { scanned ->
                val scannedPassphrase = scanned.toParanoidPassphraseQr()
                if (scannedPassphrase == null) {
                  AlertManager.shared.showAlertMsg(ParanoidSecurityStrings.invalidQr)
                  false
                } else {
                  val result = scannedPassphrases.trySend(scannedPassphrase)
                  if (result.isFailure) {
                    Log.d(TAG, "Ignoring passphrase scanned after the security view was closed")
                  }
                  closeScanner()
                  true
                }
              }
              SectionBottomSpacer()
            }
          }
        }) {
          Text(ParanoidSecurityStrings.scanQr)
        }
      }
      if (hasConfig) {
        Row(
          Modifier.fillMaxWidth().padding(horizontal = DEFAULT_PADDING),
          horizontalArrangement = Arrangement.SpaceBetween
        ) {
          Text(ParanoidSecurityStrings.enabled)
          Switch(
            checked = enabled,
            onCheckedChange = {
              enabled = it
              ParanoidSecurityStore.setEnabled(remoteHostId, contactId, it)
            }
          )
        }
      }
      SectionDividerSpaced()
      Row(
        Modifier.fillMaxWidth().padding(horizontal = DEFAULT_PADDING),
        horizontalArrangement = Arrangement.spacedBy(DEFAULT_PADDING)
      ) {
        Button(
          onClick = {
            val normalizedPassphrase = passphrase.toValidParanoidPassphrase()
            if (normalizedPassphrase == null) {
              AlertManager.shared.showAlertMsg(ParanoidSecurityStrings.invalidPhrase)
            } else {
              val savePassphrase = {
                passphrase = normalizedPassphrase
                ParanoidSecurityStore.save(remoteHostId, contactId, normalizedPassphrase)
                enabled = true
                hasConfig = true
              }
              val savedPassphrase = if (hasConfig) {
                ParanoidSecurityStore.passphrase(remoteHostId, contactId)
              } else {
                null
              }
              if (savedPassphrase != null && savedPassphrase != normalizedPassphrase) {
                AlertManager.shared.showAlertDialog(
                  title = ParanoidSecurityStrings.keyChangeTitle,
                  text = ParanoidSecurityStrings.keyChangeWarning,
                  confirmText = ParanoidSecurityStrings.replaceKey,
                  onConfirm = savePassphrase,
                  destructive = true
                )
              } else {
                savePassphrase()
              }
            }
          },
          modifier = Modifier.weight(1f)
        ) {
          Text(ParanoidSecurityStrings.save)
        }
        if (hasConfig) {
          Button(
            onClick = {
              AlertManager.shared.showAlertDialog(
                title = ParanoidSecurityStrings.keyChangeTitle,
                text = ParanoidSecurityStrings.keyChangeWarning,
                confirmText = ParanoidSecurityStrings.remove,
                onConfirm = {
                  ParanoidSecurityStore.remove(remoteHostId, contactId)
                  close()
                },
                destructive = true
              )
            },
            modifier = Modifier.weight(1f)
          ) {
            Text(ParanoidSecurityStrings.remove)
          }
        }
      }
      SectionBottomSpacer()
    }
  }
}

private fun String.toParanoidPassphraseQr(): String? {
  if (!startsWith(PARANOID_QR_PREFIX)) return null
  return removePrefix(PARANOID_QR_PREFIX).toValidParanoidPassphrase()
}

private fun String.toValidParanoidPassphrase(): String? {
  val words = trim().lowercase().split(Regex("\\s+"))
  if (
    words.size != PARANOID_PASSPHRASE_WORD_COUNT ||
    words.any { it !in ParanoidWordlist.words }
  ) return null
  return words.joinToString(" ")
}
