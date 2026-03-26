package org.sigmabank.project

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import io.ktor.client.*
import io.ktor.client.call.*
import io.ktor.client.plugins.contentnegotiation.*
import io.ktor.client.request.*
import io.ktor.http.*
import io.ktor.serialization.kotlinx.json.*
import kotlinx.coroutines.launch
import org.sigmabank.project.models.*


// Создаем единый клиент
val httpClient = HttpClient {
    install(ContentNegotiation) {
        json()
    }
}

// Простая навигация для нашего приложения
enum class CurrentScreen {
    LOGIN, REGISTER, DASHBOARD
}

@Composable
fun App() {
    MaterialTheme {
        var currentScreen by remember { mutableStateOf(CurrentScreen.LOGIN) }
        var jwtToken by remember { mutableStateOf<String?>(null) }

        // Для показа сообщения об успешной регистрации на экране логина
        var successMessage by remember { mutableStateOf<String?>(null) }

        Surface(modifier = Modifier.fillMaxSize()) {
            when (currentScreen) {
                CurrentScreen.LOGIN -> {
                    LoginScreen(
                        initialMessage = successMessage,
                        onLoginSuccess = { token ->
                            jwtToken = token
                            currentScreen = CurrentScreen.DASHBOARD
                        },
                        onNavigateToRegister = {
                            successMessage = null
                            currentScreen = CurrentScreen.REGISTER
                        }
                    )
                }

                CurrentScreen.REGISTER -> {
                    RegisterScreen(
                        onRegisterSuccess = {
                            successMessage = "Регистрация успешна! Теперь вы можете войти."
                            currentScreen = CurrentScreen.LOGIN
                        },
                        onNavigateToLogin = { currentScreen = CurrentScreen.LOGIN }
                    )
                }

                CurrentScreen.DASHBOARD -> {
                    // Если мы на Dashboard, токен точно не null
                    DashboardScreen(
                        token = jwtToken!!,
                        onLogout = {
                            jwtToken = null
                            currentScreen = CurrentScreen.LOGIN
                        }
                    )
                }
            }
        }
    }
}

@Composable
fun LoginScreen(
    initialMessage: String?,
    onLoginSuccess: (String) -> Unit,
    onNavigateToRegister: () -> Unit
) {
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val coroutineScope = rememberCoroutineScope()

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("Вход в SigmaBank", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(16.dp))

        // Показываем сообщение об успешной регистрации, если оно есть
        if (initialMessage != null) {
            Text(initialMessage, color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(8.dp))
        }

        OutlinedTextField(
            value = username,
            onValueChange = { username = it },
            label = { Text("Логин") }
        )
        Spacer(Modifier.height(8.dp))

        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            label = { Text("Пароль") },
            visualTransformation = PasswordVisualTransformation() // Скрываем пароль звездочками
        )
        Spacer(Modifier.height(16.dp))

        if (errorMessage != null) {
            Text(errorMessage!!, color = MaterialTheme.colorScheme.error)
            Spacer(Modifier.height(8.dp))
        }

        Button(onClick = {
            coroutineScope.launch {
                try {
                    val response = httpClient.post("http://localhost:8080/login") {
                        contentType(ContentType.Application.Json)
                        setBody(AuthRequest(username, password))
                    }

                    if (response.status == HttpStatusCode.OK) {
                        val tokenResponse = response.body<TokenResponse>()
                        onLoginSuccess(tokenResponse.token)
                    } else {
                        errorMessage = "Неверный логин или пароль"
                    }
                } catch (e: Exception) {
                    errorMessage = "Ошибка соединения: ${e.message}"
                }
            }
        }) {
            Text("Войти")
        }

        Spacer(Modifier.height(8.dp))

        // Кнопка перехода к регистрации
        TextButton(onClick = onNavigateToRegister) {
            Text("Нет аккаунта? Зарегистрируйтесь")
        }
    }
}

@Composable
fun RegisterScreen(
    onRegisterSuccess: () -> Unit,
    onNavigateToLogin: () -> Unit
) {
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val coroutineScope = rememberCoroutineScope()

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("Регистрация", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(16.dp))

        OutlinedTextField(
            value = username,
            onValueChange = { username = it },
            label = { Text("Придумайте логин") }
        )
        Spacer(Modifier.height(8.dp))

        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            label = { Text("Придумайте пароль") },
            visualTransformation = PasswordVisualTransformation()
        )
        Spacer(Modifier.height(16.dp))

        if (errorMessage != null) {
            Text(errorMessage!!, color = MaterialTheme.colorScheme.error)
            Spacer(Modifier.height(8.dp))
        }

        Button(onClick = {
            if (username.isBlank() || password.isBlank()) {
                errorMessage = "Заполните все поля"
                return@Button
            }

            coroutineScope.launch {
                try {
                    val response = httpClient.post("http://localhost:8080/register") {
                        contentType(ContentType.Application.Json)
                        setBody(AuthRequest(username, password))
                    }

                    when (response.status) {
                        HttpStatusCode.Created -> onRegisterSuccess()
                        HttpStatusCode.Conflict -> errorMessage = "Это имя пользователя уже занято"
                        else -> errorMessage = "Произошла ошибка при регистрации"
                    }
                } catch (e: Exception) {
                    errorMessage = "Ошибка соединения: ${e.message}"
                }
            }
        }) {
            Text("Зарегистрироваться")
        }

        Spacer(Modifier.height(8.dp))

        // Кнопка возврата ко входу
        TextButton(onClick = onNavigateToLogin) {
            Text("Уже есть аккаунт? Войти")
        }
    }
}

@Composable
fun DashboardScreen(token: String, onLogout: () -> Unit) {
    var profile by remember { mutableStateOf<UserProfile?>(null) }
    var listUsers by remember { mutableStateOf<List<UserPublicInfo>>(emptyList()) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    // Состояния для формы перевода
    var targetUser by remember { mutableStateOf("") }
    var transferAmount by remember { mutableStateOf("") }
    var transferMessage by remember { mutableStateOf<String?>(null) }

    val coroutineScope = rememberCoroutineScope()

    // Функция для обновления данных (чтобы вызывать после перевода)
    fun loadData() {
        coroutineScope.launch {
            try {
                val pRes = httpClient.get("http://localhost:8080/api/me") { bearerAuth(token) }
                if (pRes.status == HttpStatusCode.OK) profile = pRes.body()

                val uRes = httpClient.get("http://localhost:8080/api/users") { bearerAuth(token) }
                if (uRes.status == HttpStatusCode.OK) {
                    // Исключаем себя из списка абонентов
                    listUsers = uRes.body<List<UserPublicInfo>>().filter { it.username != profile?.username }
                }
            } catch (e: Exception) {
                errorMessage = "Ошибка соединения"
            }
        }
    }

    LaunchedEffect(Unit) { loadData() }

    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (profile == null) {
            CircularProgressIndicator()
            return@Column
        }

        // Профиль (сверху)
        Card(modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("Ваш профиль", style = MaterialTheme.typography.headlineMedium)
                Spacer(Modifier.height(8.dp))
                Text("Пользователь: ${profile!!.username}", style = MaterialTheme.typography.titleLarge)
                Text("Баланс: ${profile!!.balance} ₽", style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.primary)
            }
        }

        // Две колонки (вес 1f заставляет их занять оставшееся место, не выталкивая кнопку Выйти)
        Row(modifier = Modifier.weight(1f).fillMaxWidth()) {

            // ЛЕВАЯ КАРТОЧКА: ПЕРЕВОДЫ
            Card(modifier = Modifier.weight(1f).fillMaxHeight().padding(end = 8.dp)) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Перевод средств", style = MaterialTheme.typography.headlineMedium)
                    Spacer(Modifier.height(16.dp))

                    OutlinedTextField(
                        value = targetUser,
                        onValueChange = { targetUser = it },
                        label = { Text("Кому (логин)") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = transferAmount,
                        onValueChange = { transferAmount = it },
                        label = { Text("Сумма") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(16.dp))

                    Button(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            val amount = transferAmount.toDoubleOrNull()
                            if (amount != null && targetUser.isNotBlank()) {
                                coroutineScope.launch {
                                    val res = httpClient.post("http://localhost:8080/api/transfer") {
                                        bearerAuth(token)
                                        contentType(ContentType.Application.Json)
                                        // ВАЖНО: Убедитесь что импортировали TransferRequest!
                                        setBody(TransferRequest(targetUser, amount))
                                    }
                                    if (res.status == HttpStatusCode.OK) {
                                        transferMessage = "Успешно!"
                                        transferAmount = ""
                                        targetUser = ""
                                        loadData() // Обновляем баланс
                                    } else {
                                        transferMessage = "Ошибка перевода"
                                    }
                                }
                            } else {
                                transferMessage = "Введите корректные данные"
                            }
                        }
                    ) {
                        Text("Отправить")
                    }

                    if (transferMessage != null) {
                        Spacer(Modifier.height(8.dp))
                        Text(transferMessage!!, color = MaterialTheme.colorScheme.secondary)
                    }
                }
            }

            // ПРАВАЯ КАРТОЧКА: АБОНЕНТЫ
            Card(modifier = Modifier.weight(1f).fillMaxHeight().padding(start = 8.dp)) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Доступные абоненты", style = MaterialTheme.typography.headlineMedium)
                    Spacer(Modifier.height(16.dp))

                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        items(listUsers) { user ->
                            Card(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                                onClick = {
                                    // ПРИ КЛИКЕ - ПОДСТАВЛЯЕМ ИМЯ В ФОРМУ!
                                    targetUser = user.username
                                }
                            ) {
                                Row(
                                    modifier = Modifier.padding(16.dp).fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(user.username, style = MaterialTheme.typography.bodyLarge)
                                }
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        Button(onClick = onLogout) {
            Text("Выйти")
        }
    }
}