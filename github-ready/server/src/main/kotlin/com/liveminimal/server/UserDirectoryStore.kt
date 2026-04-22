package com.liveminimal.server

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

class UserDirectoryStore(
  private val json: Json,
  jdbcUrl: String = System.getenv("DB_URL")?.trim().orEmpty(),
  jdbcUser: String = System.getenv("DB_USER")?.trim().orEmpty(),
  jdbcPassword: String = System.getenv("DB_PASSWORD")?.trim().orEmpty()
) : AutoCloseable {
  private val backend: UserDirectoryBackend =
    PostgresUserDirectoryBackend(
      jdbcUrl = jdbcUrl.ifBlank { error("DB_URL is required") },
      jdbcUser = jdbcUser.ifBlank { error("DB_USER is required") },
      jdbcPassword = jdbcPassword.ifBlank { error("DB_PASSWORD is required") }
    )

  fun snapshot(onlineUserIds: Set<String>): List<UserPresenceDto> =
    backend.snapshot(onlineUserIds)

  fun search(query: String, onlineUserIds: Set<String>, limit: Int = 100): List<UserPresenceDto> =
    backend.search(query = query, onlineUserIds = onlineUserIds, limit = limit)

  suspend fun upsert(userId: String, username: String) {
    backend.upsert(userId = userId, username = username)
  }

  override fun close() {
    backend.close()
  }
}

private interface UserDirectoryBackend : AutoCloseable {
  fun snapshot(onlineUserIds: Set<String>): List<UserPresenceDto>
  fun search(query: String, onlineUserIds: Set<String>, limit: Int): List<UserPresenceDto>
  suspend fun upsert(userId: String, username: String)
}

@Serializable
private data class StoredUserRecord(
  val userId: String,
  val username: String,
  val lastSeenEpochMs: Long
)

private class PostgresUserDirectoryBackend(
  jdbcUrl: String,
  jdbcUser: String,
  jdbcPassword: String
) : UserDirectoryBackend {
  private val dataSource: HikariDataSource =
    HikariDataSource(
      HikariConfig().apply {
        this.jdbcUrl = jdbcUrl
        username = jdbcUser
        password = jdbcPassword
        driverClassName = "org.postgresql.Driver"
        maximumPoolSize = 5
        minimumIdle = 1
        connectionTimeout = 10_000
        initializationFailTimeout = -1
      }
    )

  init {
    dataSource.connection.use { conn ->
      conn.createStatement().use { statement ->
        statement.execute(
          """
          create table if not exists users (
            user_id text primary key,
            username text not null,
            last_seen_epoch_ms bigint not null default 0
          )
          """.trimIndent()
        )
        statement.execute("create index if not exists idx_users_username_lower on users (lower(username))")
        statement.execute("create index if not exists idx_users_last_seen on users (last_seen_epoch_ms desc)")
      }
    }
  }

  override fun snapshot(onlineUserIds: Set<String>): List<UserPresenceDto> =
    toPresence(loadUsers(query = "", limit = 5_000), onlineUserIds)

  override fun search(query: String, onlineUserIds: Set<String>, limit: Int): List<UserPresenceDto> =
    toPresence(loadUsers(query = query, limit = limit), onlineUserIds)

  override suspend fun upsert(userId: String, username: String) {
    val normalizedUserId = userId.trim()
    val normalizedUsername = username.trim()
    if (normalizedUserId.isBlank() || normalizedUsername.isBlank()) return

    dataSource.connection.use { conn ->
      conn.prepareStatement(
        """
        insert into users (user_id, username, last_seen_epoch_ms)
        values (?, ?, ?)
        on conflict (user_id) do update
        set username = excluded.username,
            last_seen_epoch_ms = excluded.last_seen_epoch_ms
        """.trimIndent()
      ).use { statement ->
        statement.setString(1, normalizedUserId)
        statement.setString(2, normalizedUsername)
        statement.setLong(3, System.currentTimeMillis())
        statement.executeUpdate()
      }
    }
  }

  override fun close() {
    dataSource.close()
  }

  private fun loadUsers(query: String, limit: Int): List<StoredUserRecord> {
    val normalizedQuery = query.trim()
    val sql =
      if (normalizedQuery.isBlank()) {
        """
        select user_id, username, last_seen_epoch_ms
        from users
        order by lower(username)
        limit ?
        """.trimIndent()
      } else {
        """
        select user_id, username, last_seen_epoch_ms
        from users
        where lower(username) like ? or lower(user_id) like ?
        order by lower(username)
        limit ?
        """.trimIndent()
      }

    return dataSource.connection.use { conn ->
      conn.prepareStatement(sql).use { statement ->
        if (normalizedQuery.isBlank()) {
          statement.setInt(1, limit)
        } else {
          val searchTerm = "%${normalizedQuery.lowercase()}%"
          statement.setString(1, searchTerm)
          statement.setString(2, searchTerm)
          statement.setInt(3, limit)
        }
        statement.executeQuery().use { resultSet ->
          buildList {
            while (resultSet.next()) {
              add(
                StoredUserRecord(
                  userId = resultSet.getString("user_id"),
                  username = resultSet.getString("username"),
                  lastSeenEpochMs = resultSet.getLong("last_seen_epoch_ms")
                )
              )
            }
          }
        }
      }
    }
  }
}

private fun toPresence(
  users: List<StoredUserRecord>,
  onlineUserIds: Set<String>
): List<UserPresenceDto> =
  users
    .sortedWith(
      compareByDescending<StoredUserRecord> { onlineUserIds.contains(it.userId) }
        .thenBy { it.username.lowercase() }
    )
    .map {
      UserPresenceDto(
        userId = it.userId,
        username = it.username,
        isOnline = onlineUserIds.contains(it.userId)
      )
    }
