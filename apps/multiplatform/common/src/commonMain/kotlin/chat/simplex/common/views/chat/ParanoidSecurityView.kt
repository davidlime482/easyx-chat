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
import chat.simplex.common.platform.generateSecureWordPassphrase
import chat.simplex.common.platform.ColumnWithScrollBar
import chat.simplex.common.ui.theme.DEFAULT_PADDING
import chat.simplex.common.views.helpers.*
import chat.simplex.common.views.newchat.QRCode
import chat.simplex.common.views.newchat.QRCodeScanner
import chat.simplex.res.MR
import dev.icerock.moko.resources.compose.stringResource

private const val PARANOID_QR_PREFIX = "easyx-paranoid-v1:"
private const val PARANOID_PASSPHRASE_WORD_COUNT = 8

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
  val scanQr = remember { mutableStateOf(false) }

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
        Button(onClick = { scanQr.value = !scanQr.value }) {
          Text(ParanoidSecurityStrings.scanQr)
        }
      }
      if (scanQr.value) {
        QRCodeScanner(showQRCodeScanner = scanQr) { scanned ->
          if (!scanned.startsWith(PARANOID_QR_PREFIX)) {
            AlertManager.shared.showAlertMsg(ParanoidSecurityStrings.invalidQr)
            false
          } else {
            passphrase = scanned.removePrefix(PARANOID_QR_PREFIX).trim().lowercase()
            scanQr.value = false
            true
          }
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
        horizontalArrangement = Arrangement.SpaceEvenly
      ) {
        Button(onClick = {
          val words = passphrase.trim().lowercase().split(Regex("\\s+"))
          if (words.size != PARANOID_PASSPHRASE_WORD_COUNT || words.any { it !in ParanoidWordlist.words }) {
            AlertManager.shared.showAlertMsg(ParanoidSecurityStrings.invalidPhrase)
          } else {
            val normalizedPassphrase = words.joinToString(" ")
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
        }) {
          Text(ParanoidSecurityStrings.save)
        }
        if (hasConfig) {
          TextButton(onClick = {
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
          }) {
            Text(ParanoidSecurityStrings.remove)
          }
        }
      }
      SectionBottomSpacer()
    }
  }
}
