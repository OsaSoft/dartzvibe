package cloud.osasoft.dartzvibe.data.repository

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import cloud.osasoft.dartzvibe.data.local.DartzVibeDatabase
import cloud.osasoft.dartzvibe.data.model.Player
import io.kotest.core.spec.style.FreeSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.flow.first
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/**
 * [PlayerRepositoryImpl] on a real SQLite database. Lives in androidUnitTest because [JdbcSqliteDriver] is JVM-only.
 */
@OptIn(ExperimentalUuidApi::class)
class PlayerRepositoryImplTest : FreeSpec({

    lateinit var driver: JdbcSqliteDriver
    lateinit var repository: PlayerRepositoryImpl

    beforeEach {
        driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        DartzVibeDatabase.Schema.create(driver)
        repository = PlayerRepositoryImpl(DartzVibeDatabase(driver))
    }

    afterEach {
        driver.close()
    }

    "Round trip" - {
        "Should read back a created player, by id and in the list" {
            // WHEN a player is created with every field set
            val created = repository.createPlayer(name = "Alice", nickname = "Ace", avatarColor = 3)

            // THEN it reads back the same
            created.name shouldBe "Alice"
            created.nickname shouldBe "Ace"
            created.avatarColor shouldBe 3
            repository.getPlayerById(created.id).first() shouldBe created
            repository.getAllPlayers().first() shouldBe listOf(created)
        }

        "Should read back a player without a nickname" {
            // WHEN a player is inserted with the optional fields left out
            val player = Player(id = Uuid.parse("00000000-0000-0000-0000-0000000000b1"), name = "Bob", createdAt = 5L)
            repository.insertPlayer(player)

            // THEN it reads back the same, with no nickname
            repository.getPlayerById(player.id).first() shouldBe player
        }

        "Should store a changed name, nickname and colour but keep the id and creation time" {
            // GIVEN a stored player
            val created = repository.createPlayer(name = "Alice", nickname = "Ace", avatarColor = 3)

            // WHEN it is updated, with a different creation time passed along
            repository.updatePlayer(created.copy(name = "Alicia", nickname = null, avatarColor = 7, createdAt = 0L))

            // THEN the new values are stored and the creation time is the original one
            repository.getPlayerById(created.id).first() shouldBe
                created.copy(name = "Alicia", nickname = null, avatarColor = 7)
        }

        "Should list players by name and drop a deleted one" {
            // GIVEN three players created out of order
            val carol = repository.createPlayer("Carol", null, 0)
            val alice = repository.createPlayer("Alice", null, 1)
            val bob = repository.createPlayer("Bob", null, 2)
            repository.getAllPlayers().first() shouldBe listOf(alice, bob, carol)

            // WHEN one is deleted
            repository.deletePlayer(bob.id)

            // THEN it is gone from the list and by id
            repository.getAllPlayers().first() shouldBe listOf(alice, carol)
            repository.getPlayerById(bob.id).first().shouldBeNull()
        }
    }
})
