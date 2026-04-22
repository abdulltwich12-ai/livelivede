package com.liveminimal.server

import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

internal class LiveState {
  private data class LiveMutable(
    val liveId: String,
    val hostUserId: String,
    val hostUsername: String,
    var title: String,
    var playbackUrl: String?,
    val startedAtEpochMs: Long,
    val scheduledStartAtEpochMs: Long?,
    var status: String,
    val isPrivate: Boolean,
    val entryCostSparkz: Long,
    val viewers: MutableSet<String>,
    var likeCount: Int,
    var commentCount: Int,
    var flagged: Boolean
  )

  private val livesById = ConcurrentHashMap<String, LiveMutable>()
  private val chatByLiveId = ConcurrentHashMap<String, CopyOnWriteArrayList<ChatMessageDto>>()
  private val analyticsByLiveId = ConcurrentHashMap<String, Pair<Int, Long>>()
  private val watchStartByKey = ConcurrentHashMap<String, Long>()

  fun snapshotLives(): List<LiveSessionDto> =
    livesById.values
      .sortedByDescending { it.startedAtEpochMs }
      .map { it.toDto() }

  fun startLive(
    hostUserId: String,
    hostUsername: String,
    title: String,
    playbackUrl: String?,
    initialStatus: String,
    scheduledStartAtEpochMs: Long?,
    isPrivate: Boolean,
    entryCostSparkz: Long
  ): String {
    val id = UUID.randomUUID().toString()
    livesById[id] = LiveMutable(
      liveId = id,
      hostUserId = hostUserId,
      hostUsername = hostUsername,
      title = title.ifBlank { "Live" },
      playbackUrl = playbackUrl,
      startedAtEpochMs = System.currentTimeMillis(),
      scheduledStartAtEpochMs = scheduledStartAtEpochMs,
      status = initialStatus,
      isPrivate = isPrivate,
      entryCostSparkz = entryCostSparkz,
      viewers = ConcurrentHashMap.newKeySet(),
      likeCount = 0,
      commentCount = 0,
      flagged = false
    )
    return id
  }

  fun updateLiveStatus(liveId: String, status: String, playbackUrl: String?) {
    livesById[liveId]?.let {
      it.status = status
      if (playbackUrl != null) {
        it.playbackUrl = playbackUrl
      }
    }
  }

  fun endLive(liveId: String) {
    livesById[liveId]?.status = "ENDED"
  }

  fun like(liveId: String) {
    livesById[liveId]?.let { it.likeCount += 1 }
  }

  fun comment(liveId: String) {
    livesById[liveId]?.let { it.commentCount += 1 }
  }

  fun flag(liveId: String) {
    livesById[liveId]?.flagged = true
  }

  fun unflag(liveId: String) {
    livesById[liveId]?.flagged = false
  }

  fun addChat(message: ChatMessageDto): ChatMessageDto {
    val list = chatByLiveId.computeIfAbsent(message.liveId) { CopyOnWriteArrayList() }
    list.add(message)
    while (list.size > 200) list.removeAt(0)
    return message
  }

  fun watchStart(liveId: String, userId: String) {
    val key = "$liveId|$userId"
    watchStartByKey.putIfAbsent(key, System.currentTimeMillis())
    livesById[liveId]?.viewers?.add(userId)
    analyticsByLiveId.compute(liveId) { _, cur ->
      val (views, watch) = cur ?: (0 to 0L)
      (views + 1) to watch
    }
  }

  fun watchStop(liveId: String, userId: String) {
    val key = "$liveId|$userId"
    val start = watchStartByKey.remove(key)
    if (start != null) {
      val elapsed = (System.currentTimeMillis() - start).coerceAtLeast(0)
      analyticsByLiveId.compute(liveId) { _, cur ->
        val (views, watch) = cur ?: (0 to 0L)
        views to (watch + elapsed)
      }
    }
    livesById[liveId]?.viewers?.remove(userId)
  }

  fun analytics(liveId: String): ServerAnalytics? {
    val cur = analyticsByLiveId[liveId] ?: return null
    return ServerAnalytics(liveId = liveId, views = cur.first, totalWatchMs = cur.second)
  }

  private fun LiveMutable.toDto(): LiveSessionDto =
    LiveSessionDto(
      liveId = liveId,
      hostUserId = hostUserId,
      hostUsername = hostUsername,
      title = title,
      playbackUrl = playbackUrl,
      startedAtEpochMs = startedAtEpochMs,
      scheduledStartAtEpochMs = scheduledStartAtEpochMs,
      status = status,
      isPrivate = isPrivate,
      entryCostSparkz = entryCostSparkz,
      viewerCount = viewers.size,
      likeCount = likeCount,
      commentCount = commentCount,
      flagged = flagged
    )
}
