package chat.simplex.app

import chat.simplex.common.model.ChatItem
import chat.simplex.common.model.MREmojiChar
import chat.simplex.common.model.ParanoidReaction
import chat.simplex.common.model.ParanoidWordlist
import chat.simplex.common.model.withParanoidReaction
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ParanoidSecurityTest {
  @Test
  fun linkedWordListHas2048UniqueWords() {
    assertEquals(2048, ParanoidWordlist.words.size)
    assertEquals(2048, ParanoidWordlist.words.toSet().size)
  }

  @Test
  fun encryptedReactionRecordsAggregateAndRemoveCorrectly() {
    val item = ChatItem.getSampleData()
    val reaction = ParanoidReaction("message-id", MREmojiChar.Heart, add = true)

    val ownReaction = item.withParanoidReaction(reaction, userReacted = true)
    val peerReaction = ownReaction.withParanoidReaction(reaction, userReacted = false)
    val peerRemoved = peerReaction.withParanoidReaction(reaction.copy(add = false), userReacted = false)

    assertEquals(2, peerReaction.reactions.single().totalReacted)
    assertTrue(peerReaction.reactions.single().userReacted)
    assertEquals(1, peerRemoved.reactions.single().totalReacted)
    assertTrue(peerRemoved.reactions.single().userReacted)
    assertTrue(item.reactions.isEmpty())
  }
}
