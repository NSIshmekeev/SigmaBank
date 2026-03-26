package org.sigmabank.project

// Не мое
import io.ktor.server.application.*
import io.ktor.server.engine.*
import io.ktor.server.netty.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import org.jetbrains.exposed.sql.*
import org.jetbrains.exposed.sql.transactions.transaction

// Новые импорты для Auth, JWT, JSON и Argon2
import com.auth0.jwt.JWT
import com.auth0.jwt.algorithms.Algorithm
import de.mkammerer.argon2.Argon2Factory
import io.ktor.http.*
import io.ktor.serialization.kotlinx.json.*
import io.ktor.server.auth.*
import io.ktor.server.auth.jwt.*
import io.ktor.server.plugins.contentnegotiation.*
import io.ktor.server.request.*
import io.ktor.server.plugins.swagger.*
import io.ktor.server.plugins.cors.routing.*
import io.ktor.http.HttpMethod
import io.ktor.http.HttpHeaders
import java.security.KeyPairGenerator
import java.security.interfaces.RSAPrivateKey
import java.security.interfaces.RSAPublicKey
import java.util.*

// Мое
import org.sigmabank.project.db.tables.UsersTable
import org.sigmabank.project.models.*


fun main() {
    val config = HikariConfig().apply {
        jdbcUrl = "jdbc:postgresql://localhost:5433/mydatabase"
        driverClassName = "org.postgresql.Driver"
        username = "myuser"
        password = "mypassword"
        maximumPoolSize = 3
    }
    val dataSource = HikariDataSource(config)
    Database.connect(dataSource)

    transaction {
        SchemaUtils.create(
            UsersTable
        )
    }

    embeddedServer(Netty, port = SERVER_PORT, host = "0.0.0.0", module = Application::module)
        .start(wait = true)
}

fun Application.module() {
    val keyPairGenerator = KeyPairGenerator.getInstance("RSA")
    keyPairGenerator.initialize(2048)
    val keyPair = keyPairGenerator.generateKeyPair()
    val publicKey = keyPair.public as RSAPublicKey
    val privateKey = keyPair.private as RSAPrivateKey

    val jwtAlgorithm = Algorithm.RSA256(publicKey, privateKey)
    val issuer = "http://localhost:8080/"
    val audience = "http://localhost:8080/hello"
    val myRealm = "Access to SigmaBank"

    val argon2 = Argon2Factory.create()

    install(ContentNegotiation) {
        json()
    }

    install(CORS) {
        anyHost() // Разрешаем запросы с любых хостов (Swagger, ваш Desktop, Web)

        allowMethod(HttpMethod.Options) // Обязательно разрешаем OPTIONS
        allowMethod(HttpMethod.Put)
        allowMethod(HttpMethod.Patch)
        allowMethod(HttpMethod.Delete)

        allowHeader(HttpHeaders.ContentType) // Разрешаем передавать JSON
        allowHeader(HttpHeaders.Authorization) // Разрешаем передавать JWT токен
    }

    install(Authentication) {
        jwt("auth-jwt") {
            realm = myRealm
            verifier(
                JWT.require(jwtAlgorithm)
                    .withAudience(audience)
                    .withIssuer(issuer)
                    .build()
            )
            validate { credential ->
                if (credential.payload.getClaim("username").asString() != "") {
                    JWTPrincipal(credential.payload)
                } else null
            }
        }
    }


    routing {
        swaggerUI(path = "swagger", swaggerFile = "openapi/documentation.yaml")

        get("/") {
            call.respondText("Ktor: ${Greeting().greet()}")
        }
        // РЕГИСТРАЦИЯ
        post("/register") {
            val request = call.receive<AuthRequest>()

            // Хэшируем пароль с помощью Argon2
            val hashedPwd = argon2.hash(10, 65536, 1, request.password.toCharArray())

            val isSuccess = transaction {
                // Предполагается, что в UsersTable есть колонки: username, passwordHash, balance
                val existing = UsersTable.select { UsersTable.username eq request.username }.singleOrNull()
                if (existing != null) return@transaction false

                UsersTable.insert {
                    it[username] = request.username
                    it[passwordHash] = hashedPwd
                    it[balance] = 1000.0 // Стартовый баланс
                }
                true
            }

            argon2.wipeArray(request.password.toCharArray()) // Очищаем память от пароля

            if (isSuccess) {
                call.respond(HttpStatusCode.Created, "Пользователь зарегистрирован")
            } else {
                call.respond(HttpStatusCode.Conflict, "Имя пользователя уже занято")
            }
        }

        // ЛОГИН
        post("/login") {
            val request = call.receive<AuthRequest>()

            val userRecord = transaction {
                UsersTable.select { UsersTable.username eq request.username }.singleOrNull()
            }

            if (userRecord == null) {
                return@post call.respond(HttpStatusCode.Unauthorized, "Неверный логин или пароль")
            }

            val storedHash = userRecord[UsersTable.passwordHash]

            // Проверяем пароль через Argon2
            val isPasswordCorrect = argon2.verify(storedHash, request.password.toCharArray())
            argon2.wipeArray(request.password.toCharArray()) // Очищаем память

            if (isPasswordCorrect) {
                // Создаем JWT токен с алгоритмом RS256
                val token = JWT.create()
                    .withAudience(audience)
                    .withIssuer(issuer)
                    .withClaim("username", request.username)
                    .withExpiresAt(Date(System.currentTimeMillis() + 86400000)) // 24 часа
                    .sign(jwtAlgorithm)

                call.respond(TokenResponse(token))
            } else {
                call.respond(HttpStatusCode.Unauthorized, "Неверный логин или пароль")
            }
        }

        // ЗАЩИЩЕННАЯ ЗОНА (Доступна только с Bearer токеном)
        authenticate("auth-jwt") {
            get("/api/me") {
                val principal = call.principal<JWTPrincipal>()
                val username = principal!!.payload.getClaim("username").asString()

                val userBalance = transaction {
                    UsersTable.select { UsersTable.username eq username }
                        .singleOrNull()?.get(UsersTable.balance) ?: 0.0
                }

                call.respond(UserProfile(username, userBalance))
            }

            get("/api/users") {
                val principal = call.principal<JWTPrincipal>()
                val users = transaction {
                    UsersTable.selectAll().map { row->
                        UserPublicInfo(
                            username = row[UsersTable.username],
                        )
                    }
                }
                call.respond(users)
            }

            post("/api/transfer") {
                val principal = call.principal<JWTPrincipal>()
                val fromUser = principal!!.payload.getClaim("username").asString()
                val request = call.receive<TransferRequest>()

                if (request.amount <= 0 || request.toUsername == fromUser) {
                    return@post call.respond(HttpStatusCode.BadRequest, "Некорректная сумма или получатель")
                }

                val success = transaction {
                    // Ищем отправителя и получателя
                    val sender = UsersTable.select { UsersTable.username eq fromUser }.singleOrNull()
                    val receiver = UsersTable.select { UsersTable.username eq request.toUsername }.singleOrNull()

                    if (sender == null || receiver == null) return@transaction false

                    val senderBalance = sender[UsersTable.balance]
                    if (senderBalance < request.amount) return@transaction false // Нет денег

                    // Списываем у отправителя
                    UsersTable.update({ UsersTable.username eq fromUser }) {
                        it[balance] = senderBalance - request.amount
                    }
                    // Начисляем получателю
                    UsersTable.update({ UsersTable.username eq request.toUsername }) {
                        it[balance] = receiver[UsersTable.balance] + request.amount
                    }
                    true
                }

                if (success) {
                    call.respond(HttpStatusCode.OK, "Перевод успешен")
                } else {
                    call.respond(HttpStatusCode.BadRequest, "Ошибка перевода (недостаточно средств)")
                }
            }
        }
    }
}