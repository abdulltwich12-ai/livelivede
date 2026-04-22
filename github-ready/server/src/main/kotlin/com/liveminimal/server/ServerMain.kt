package com.liveminimal.server

import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationStopped
import io.ktor.server.application.call
import io.ktor.server.application.install
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.request.receive
import io.ktor.server.request.host
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.http.HttpStatusCode
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import io.ktor.server.websocket.WebSockets
import io.ktor.server.websocket.webSocket
import io.ktor.websocket.CloseReason
import io.ktor.websocket.Frame
import io.ktor.websocket.WebSocketSession
import io.ktor.websocket.close
import io.ktor.websocket.readText
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.channels.consumeEach
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.encodeToString
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

fun main() {
  val port = System.getenv("PORT")?.toIntOrNull() ?: 8080
  embeddedServer(Netty, port = port, host = "0.0.0.0", module = Application::module).start(wait = true)
}

private fun streamBaseUrl(
  envName: String,
  scheme: String,
  host: String,
  port: Int,
  appName: String
): String {
  val configured = System.getenv(envName)?.trim().orEmpty()
  if (configured.isNotBlank()) {
    val normalized = configured.trimEnd('/')
    return if (normalized.endsWith("/$appName")) normalized else "$normalized/$appName"
  }
  return "$scheme://$host:$port/$appName"
}

fun Application.module() {
  install(ContentNegotiation) {
    json(
      Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        classDiscriminator = "_kind"
      }
    )
  }

  install(WebSockets)

  val json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    classDiscriminator = "_kind"
  }

  val state = LiveState()
  val connections = ConcurrentHashMap<String, Connection>()
  val connectionsByUserId = ConcurrentHashMap<String, String>()
  val usernamesByUserId = ConcurrentHashMap<String, String>()
  val userDirectory = UserDirectoryStore(json = json)
  val sendMutex = Mutex()

  environment.monitor.subscribe(ApplicationStopped) {
    userDirectory.close()
  }

  fun livesMessage(): ServerLives = ServerLives(lives = state.snapshotLives())
  fun usersMessage(): ServerUsers =
    ServerUsers(
      users = userDirectory.snapshot(onlineUserIds = connectionsByUserId.keys)
    )

  suspend fun broadcast(message: ServerMessage) {
    val payload = json.encodeToString(message)
    sendMutex.withLock {
      connections.values.forEach { conn ->
        runCatching { conn.session.send(Frame.Text(payload)) }
      }
    }
  }

  routing {
    get("/") { call.respondText("live-minimal server") }

    get("/stream-config") {
      val userId = call.request.queryParameters["userId"].orEmpty().ifBlank { "user" }
      val host = System.getenv("STREAM_HOST")?.takeUnless { it.isBlank() } ?: call.request.host()
      val rtmpPort = System.getenv("STREAM_RTMP_PORT")?.toIntOrNull() ?: 1935
      val hlsPort = System.getenv("STREAM_HLS_PORT")?.toIntOrNull() ?: 8088
      val appName = System.getenv("STREAM_APP") ?: "live"
      val streamName = "$userId-${UUID.randomUUID().toString().substring(0, 8)}"
      val rtmpBaseUrl = streamBaseUrl("STREAM_PUBLIC_RTMP_BASE_URL", "rtmp", host, rtmpPort, appName)
      val playbackBaseUrl = streamBaseUrl("STREAM_PUBLIC_PLAYBACK_BASE_URL", "http", host, hlsPort, appName)
      call.respond(
        StreamConfigDto(
          rtmpUrl = "$rtmpBaseUrl/$streamName",
          playbackUrl = "$playbackBaseUrl/$streamName.m3u8"
        )
      )
    }

    get("/users") {
      val query = call.request.queryParameters["query"].orEmpty()
      val limit = call.request.queryParameters["limit"]?.toIntOrNull()?.coerceIn(1, 200) ?: 100
      call.respond(
        ServerUsers(
          users = userDirectory.search(query = query, onlineUserIds = connectionsByUserId.keys, limit = limit)
        )
      )
    }

    post("/users/sync") {
      val request = call.receive<SyncUserRequest>()
      val userId = request.userId.trim()
      val username = request.username.trim()
      if (userId.isBlank() || username.isBlank()) {
        call.respond(HttpStatusCode.BadRequest)
        return@post
      }
      userDirectory.upsert(userId = userId, username = username)
      call.respond(HttpStatusCode.NoContent)
    }

    webSocket("/ws") {
      val connId = UUID.randomUUID().toString()
      val conn = Connection(connId, this)
      connections[connId] = conn

      runCatching {
        send(Frame.Text(json.encodeToString(livesMessage())))
      }

      try {
        incoming.consumeEach { frame ->
          val text = (frame as? Frame.Text)?.readText() ?: return@consumeEach
          val obj = runCatching { json.parseToJsonElement(text) as JsonObject }.getOrNull() ?: return@consumeEach
          val type = obj["type"]?.jsonPrimitive?.content ?: return@consumeEach

          when (type) {
            "hello" -> {
              val msg = json.decodeFromJsonElement<ClientHello>(obj)
              conn.userId = msg.userId
              conn.username = msg.username
              connectionsByUserId[msg.userId] = connId
              usernamesByUserId[msg.userId] = msg.username
              userDirectory.upsert(userId = msg.userId, username = msg.username)
              broadcast(usersMessage())
            }
            "startLive" -> {
              val msg = json.decodeFromJsonElement<ClientStartLive>(obj)
              val userId = conn.userId ?: return@consumeEach
              val username = conn.username ?: return@consumeEach
              val liveId =
                state.startLive(
                  hostUserId = userId,
                  hostUsername = username,
                  title = msg.title,
                  playbackUrl = msg.playbackUrl,
                  initialStatus = msg.initialStatus,
                  scheduledStartAtEpochMs = msg.scheduledStartAtEpochMs,
                  isPrivate = msg.isPrivate,
                  entryCostSparkz = msg.entryCostSparkz
                )
              runCatching { send(Frame.Text(json.encodeToString(ServerStarted(liveId = liveId, clientId = msg.clientId)))) }
              broadcast(livesMessage())
            }
            "updateLiveStatus" -> {
              val msg = json.decodeFromJsonElement<ClientUpdateLiveStatus>(obj)
              state.updateLiveStatus(msg.liveId, msg.status, msg.playbackUrl)
              broadcast(livesMessage())
            }
            "endLive" -> {
              val msg = json.decodeFromJsonElement<ClientEndLive>(obj)
              state.endLive(msg.liveId)
              broadcast(livesMessage())
            }
            "like" -> {
              val msg = json.decodeFromJsonElement<ClientLike>(obj)
              state.like(msg.liveId)
              broadcast(livesMessage())
              val u = conn.userId ?: return@consumeEach
              broadcast(ServerReaction(liveId = msg.liveId, userId = u, reaction = "like", createdAtEpochMs = System.currentTimeMillis()))
            }
            "comment" -> {
              val msg = json.decodeFromJsonElement<ClientComment>(obj)
              state.comment(msg.liveId)
              broadcast(livesMessage())
            }
            "chat" -> {
              val msg = json.decodeFromJsonElement<ClientChat>(obj)
              val u = conn.userId ?: return@consumeEach
              val name = conn.username ?: return@consumeEach
              state.comment(msg.liveId)
              val chat = state.addChat(
                ChatMessageDto(
                  messageId = UUID.randomUUID().toString(),
                  liveId = msg.liveId,
                  userId = u,
                  username = name,
                  text = msg.text,
                  createdAtEpochMs = System.currentTimeMillis()
                )
              )
              broadcast(livesMessage())
              broadcast(ServerChat(message = chat))
            }
            "flag" -> {
              val msg = json.decodeFromJsonElement<ClientFlag>(obj)
              state.flag(msg.liveId)
              broadcast(livesMessage())
            }
            "unflag" -> {
              val msg = json.decodeFromJsonElement<ClientUnflag>(obj)
              state.unflag(msg.liveId)
              broadcast(livesMessage())
            }
            "watchStart" -> {
              val msg = json.decodeFromJsonElement<ClientWatchStart>(obj)
              val u = conn.userId ?: return@consumeEach
              state.watchStart(msg.liveId, u)
              broadcast(livesMessage())
              state.analytics(msg.liveId)?.let { broadcast(it) }
            }
            "watchStop" -> {
              val msg = json.decodeFromJsonElement<ClientWatchStop>(obj)
              val u = conn.userId ?: return@consumeEach
              state.watchStop(msg.liveId, u)
              broadcast(livesMessage())
              state.analytics(msg.liveId)?.let { broadcast(it) }
            }
            "dm" -> {
              val msg = json.decodeFromJsonElement<ClientDm>(obj)
              val fromUserId = conn.userId ?: return@consumeEach
              val fromUsername = conn.username ?: return@consumeEach
              val toUserId = msg.toUserId
              val toUsername = usernamesByUserId[toUserId] ?: toUserId
              val threadId = listOf(fromUserId, toUserId).sorted().joinToString("|")
              val dm = DmMessageDto(
                messageId = UUID.randomUUID().toString(),
                threadId = threadId,
                fromUserId = fromUserId,
                toUserId = toUserId,
                peerUserId = fromUserId,
                peerUsername = fromUsername,
                text = msg.text,
                createdAtEpochMs = System.currentTimeMillis()
              )
              val payloadToSender = json.encodeToString(ServerDm(message = dm.copy(peerUserId = toUserId, peerUsername = toUsername)))
              runCatching { send(Frame.Text(payloadToSender)) }
              val toConnId = connectionsByUserId[toUserId]
              if (toConnId != null) {
                val toConn = connections[toConnId]
                val payloadToRecipient = json.encodeToString(ServerDm(message = dm.copy(peerUserId = fromUserId, peerUsername = fromUsername)))
                if (toConn != null) runCatching { toConn.session.send(Frame.Text(payloadToRecipient)) }
              }
            }
            "gift" -> {
              val msg = json.decodeFromJsonElement<ClientGift>(obj)
              val fromUserId = conn.userId ?: return@consumeEach
              val fromUsername = conn.username ?: return@consumeEach
              val gift = GiftMessageDto(
                eventId = UUID.randomUUID().toString(),
                liveId = msg.liveId,
                senderUserId = fromUserId,
                senderUsername = fromUsername,
                giftId = msg.giftId,
                giftIcon = msg.giftIcon,
                giftName = msg.giftName,
                costSparkz = msg.costSparkz,
                createdAtEpochMs = System.currentTimeMillis()
              )
              broadcast(ServerGift(gift = gift))
            }
          }
        }
      } finally {
        connections.remove(connId)
        conn.userId?.let { connectionsByUserId.remove(it, connId) }
        val userId = conn.userId
        if (userId != null) {
          usernamesByUserId.remove(userId)
          state.snapshotLives().filter { it.status == "LIVE" }.forEach { live ->
            state.watchStop(live.liveId, userId)
          }
          broadcast(livesMessage())
          broadcast(usersMessage())
        }
        runCatching { close(CloseReason(CloseReason.Codes.NORMAL, "bye")) }
      }
    }
  }
}

@Serializable
private data class SyncUserRequest(
  val userId: String,
  val username: String
)

@Serializable
private data class StreamConfigDto(
  val rtmpUrl: String,
  val playbackUrl: String
)

private data class Connection(
  val id: String,
  val session: WebSocketSession,
  var userId: String? = null,
  var username: String? = null
)
