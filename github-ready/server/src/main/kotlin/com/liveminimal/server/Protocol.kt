package com.liveminimal.server

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class LiveSessionDto(
  val liveId: String,
  val hostUserId: String,
  val hostUsername: String,
  val title: String,
  val playbackUrl: String?,
  val startedAtEpochMs: Long,
  val scheduledStartAtEpochMs: Long? = null,
  val status: String,
  val isPrivate: Boolean = false,
  val entryCostSparkz: Long = 0,
  val viewerCount: Int,
  val likeCount: Int,
  val commentCount: Int,
  val flagged: Boolean
)

@Serializable
data class ChatMessageDto(
  val messageId: String,
  val liveId: String,
  val userId: String,
  val username: String,
  val text: String,
  val createdAtEpochMs: Long
)

@Serializable
data class UserPresenceDto(
  val userId: String,
  val username: String,
  val isOnline: Boolean
)

@Serializable
sealed interface ClientMessage {
  val type: String
}

@Serializable
@SerialName("hello")
data class ClientHello(
  override val type: String = "hello",
  val userId: String,
  val username: String
) : ClientMessage

@Serializable
@SerialName("startLive")
data class ClientStartLive(
  override val type: String = "startLive",
  val title: String,
  val playbackUrl: String?,
  val initialStatus: String = "PREPARING",
  val scheduledStartAtEpochMs: Long? = null,
  val isPrivate: Boolean = false,
  val entryCostSparkz: Long = 0,
  val clientId: String? = null
) : ClientMessage

@Serializable
@SerialName("updateLiveStatus")
data class ClientUpdateLiveStatus(
  override val type: String = "updateLiveStatus",
  val liveId: String,
  val status: String,
  val playbackUrl: String? = null
) : ClientMessage

@Serializable
@SerialName("endLive")
data class ClientEndLive(
  override val type: String = "endLive",
  val liveId: String
) : ClientMessage

@Serializable
@SerialName("like")
data class ClientLike(
  override val type: String = "like",
  val liveId: String
) : ClientMessage

@Serializable
@SerialName("comment")
data class ClientComment(
  override val type: String = "comment",
  val liveId: String
) : ClientMessage

@Serializable
@SerialName("chat")
data class ClientChat(
  override val type: String = "chat",
  val liveId: String,
  val text: String
) : ClientMessage

@Serializable
@SerialName("flag")
data class ClientFlag(
  override val type: String = "flag",
  val liveId: String
) : ClientMessage

@Serializable
@SerialName("unflag")
data class ClientUnflag(
  override val type: String = "unflag",
  val liveId: String
) : ClientMessage

@Serializable
@SerialName("watchStart")
data class ClientWatchStart(
  override val type: String = "watchStart",
  val liveId: String
) : ClientMessage

@Serializable
@SerialName("watchStop")
data class ClientWatchStop(
  override val type: String = "watchStop",
  val liveId: String
) : ClientMessage

@Serializable
@SerialName("dm")
data class ClientDm(
  override val type: String = "dm",
  val toUserId: String,
  val text: String
) : ClientMessage

@Serializable
@SerialName("gift")
data class ClientGift(
  override val type: String = "gift",
  val liveId: String,
  val giftId: String,
  val giftIcon: String,
  val giftName: String,
  val costSparkz: Long
) : ClientMessage

@Serializable
sealed interface ServerMessage {
  val type: String
}

@Serializable
@SerialName("started")
data class ServerStarted(
  override val type: String = "started",
  val liveId: String,
  val clientId: String? = null
) : ServerMessage

@Serializable
@SerialName("lives")
data class ServerLives(
  override val type: String = "lives",
  val lives: List<LiveSessionDto>
) : ServerMessage

@Serializable
@SerialName("users")
data class ServerUsers(
  override val type: String = "users",
  val users: List<UserPresenceDto>
) : ServerMessage

@Serializable
@SerialName("chat")
data class ServerChat(
  override val type: String = "chat",
  val message: ChatMessageDto
) : ServerMessage

@Serializable
@SerialName("reaction")
data class ServerReaction(
  override val type: String = "reaction",
  val liveId: String,
  val userId: String,
  val reaction: String,
  val createdAtEpochMs: Long
) : ServerMessage

@Serializable
@SerialName("dm")
data class ServerDm(
  override val type: String = "dm",
  val message: DmMessageDto
) : ServerMessage

@Serializable
@SerialName("analytics")
data class ServerAnalytics(
  override val type: String = "analytics",
  val liveId: String,
  val views: Int,
  val totalWatchMs: Long
) : ServerMessage

@Serializable
@SerialName("gift")
data class ServerGift(
  override val type: String = "gift",
  val gift: GiftMessageDto
) : ServerMessage

@Serializable
data class DmMessageDto(
  val messageId: String,
  val threadId: String,
  val fromUserId: String,
  val toUserId: String,
  val peerUserId: String,
  val peerUsername: String,
  val text: String,
  val createdAtEpochMs: Long
)

@Serializable
data class GiftMessageDto(
  val eventId: String,
  val liveId: String,
  val senderUserId: String,
  val senderUsername: String,
  val giftId: String,
  val giftIcon: String,
  val giftName: String,
  val costSparkz: Long,
  val createdAtEpochMs: Long
)
