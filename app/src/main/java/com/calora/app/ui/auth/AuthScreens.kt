package com.calora.app.ui.auth

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.calora.app.AppContainer
import com.calora.app.data.repo.AuthError
import com.calora.app.domain.Fmt
import com.calora.app.ui.Page
import com.calora.app.ui.appViewModel
import com.calora.app.ui.components.ButtonTone
import com.calora.app.ui.components.CaloraButton
import com.calora.app.ui.components.ErrorBlock
import com.calora.app.ui.components.Hairline
import com.calora.app.ui.components.InkRule
import com.calora.app.ui.components.Kicker
import com.calora.app.ui.components.LineField
import com.calora.app.ui.components.Measure
import com.calora.app.ui.components.NoteBlock
import com.calora.app.ui.components.TextAction
import com.calora.app.ui.components.Wordmark
import com.calora.app.ui.theme.Calora
import com.calora.app.ui.theme.Space
import kotlinx.coroutines.launch
import java.time.LocalDate

class AuthViewModel(private val c: AppContainer) : ViewModel() {
    var name by mutableStateOf("")
    var email by mutableStateOf("")
    var password by mutableStateOf("")
    var loading by mutableStateOf(false); private set
    var error by mutableStateOf<String?>(null); private set
    var fieldError by mutableStateOf<Pair<String, String>?>(null); private set
    val cloud get() = c.auth.cloudAvailable

    fun submit(signUp: Boolean) {
        if (loading) return
        fieldError = localCheck(signUp)
        if (fieldError != null) return
        loading = true; error = null
        viewModelScope.launch {
            try {
                if (signUp) c.auth.signUp(name, email, password) else c.auth.signIn(email, password)
                c.foods.ensureSeeded()
            } catch (e: AuthError) {
                error = e.message
            } catch (e: Exception) {
                error = "Что-то пошло не так. Попробуйте ещё раз"
            } finally {
                loading = false
            }
        }
    }

    private fun localCheck(signUp: Boolean): Pair<String, String>? = when {
        signUp && name.isBlank() -> "name" to "Как к вам обращаться?"
        !email.contains('@') || !email.substringAfter('@').contains('.') -> "email" to "Проверьте адрес почты"
        password.isEmpty() -> "password" to "Введите пароль"
        signUp && password.length < 8 -> "password" to "Минимум 8 символов"
        signUp && (password.none { it.isDigit() } || password.none { it.isLetter() }) -> "password" to "Добавьте буквы и цифры"
        else -> null
    }

    fun err(field: String) = fieldError?.takeIf { it.first == field }?.second
}

/** A magazine cover, not a carousel: masthead, headline, a three-line contents list. */
@Composable
fun WelcomeScreen(onSignIn: () -> Unit, onSignUp: () -> Unit) {
    val c = Calora.colors
    val today = LocalDate.now()
    Column(Modifier.fillMaxSize().background(c.paper).statusBarsPadding().navigationBarsPadding()) {
        Measure {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = Space.gutter)) {
                Row(Modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Wordmark()
                    Spacer(Modifier.weight(1f))
                    Kicker("№ ${today.dayOfYear} · ${Fmt.month(today)}")
                }
                Spacer(Modifier.height(10.dp))
                InkRule()
                Spacer(Modifier.height(48.dp))
                Kicker("Дневник питания", index = "00")
                Spacer(Modifier.height(16.dp))
                Text(
                    buildAnnotatedString {
                        append("Ешьте\nспокойно.\n")
                        withStyle(SpanStyle(color = c.tomato)) { append("Считайте") }
                        append("\nточно.")
                    },
                    style = Calora.type.hero.copy(fontSize = 56.sp, lineHeight = 58.sp),
                    color = c.ink,
                )
                Spacer(Modifier.height(20.dp))
                Text(
                    "Калории и БЖУ без ощущения диеты: база продуктов, сканер штрихкодов, оценка блюда по фото и честная статистика.",
                    style = Calora.type.body, color = c.inkSoft,
                )
                Spacer(Modifier.height(40.dp))
                listOf(
                    "01" to "Дневник и БЖУ" to "Каждый приём пищи — в граммах, без округлений",
                    "02" to "Сканер" to "Штрихкод или фото тарелки",
                    "03" to "Прогресс" to "Вес, цели и аналитика по вашим записям",
                ).forEach { (head, desc) ->
                    Hairline()
                    Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), verticalAlignment = Alignment.Top) {
                        Text(head.first, style = Calora.type.labelStrong, color = c.tomato, modifier = Modifier.width(40.dp).padding(top = 3.dp))
                        Column(Modifier.weight(1f)) {
                            Text(head.second, style = Calora.type.subtitle, color = c.ink)
                            Text(desc, style = Calora.type.small, color = c.inkSoft)
                        }
                    }
                }
                Hairline()
                Spacer(Modifier.height(40.dp))
                CaloraButton("Создать аккаунт", onSignUp, Modifier.fillMaxWidth())
                Spacer(Modifier.height(10.dp))
                CaloraButton("Войти", onSignIn, Modifier.fillMaxWidth(), tone = ButtonTone.Outline)
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
fun SignInScreen(onBack: () -> Unit, onSwitch: () -> Unit) {
    val vm = appViewModel(key = "signin") { AuthViewModel(it) }
    val focus = LocalFocusManager.current
    Page(
        kicker = "Вход", title = "С возвращением", onBack = onBack,
        lede = if (vm.cloud) "Войдите, чтобы дневник синхронизировался между устройствами." else "Данные хранятся на этом устройстве.",
        bottom = {
            CaloraButton("Войти", { focus.clearFocus(); vm.submit(false) }, Modifier.fillMaxWidth(), loading = vm.loading)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) { TextAction("Нет аккаунта? Регистрация", onClick = onSwitch) }
        },
    ) {
        LineField(vm.email, { vm.email = it.trim() }, "Почта", placeholder = "name@mail.ru", keyboardType = KeyboardType.Email, error = vm.err("email"), onIme = { focus.moveFocus(FocusDirection.Down) })
        Spacer(Modifier.height(Space.xl))
        LineField(vm.password, { vm.password = it }, "Пароль", password = true, imeAction = ImeAction.Done, error = vm.err("password"), onIme = { focus.clearFocus(); vm.submit(false) })
        vm.error?.let { Spacer(Modifier.height(Space.xl)); ErrorBlock(it) }
    }
}

@Composable
fun SignUpScreen(onBack: () -> Unit, onSwitch: () -> Unit) {
    val vm = appViewModel(key = "signup") { AuthViewModel(it) }
    val focus = LocalFocusManager.current
    Page(
        kicker = "Регистрация", title = "Новый дневник", onBack = onBack,
        lede = "Три поля — и можно записывать первый завтрак. Цели рассчитаем на следующем шаге.",
        bottom = {
            CaloraButton("Продолжить", { focus.clearFocus(); vm.submit(true) }, Modifier.fillMaxWidth(), loading = vm.loading)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) { TextAction("Уже есть аккаунт? Войти", onClick = onSwitch) }
        },
    ) {
        LineField(vm.name, { vm.name = it.take(40) }, "Имя", placeholder = "Анна", error = vm.err("name"), onIme = { focus.moveFocus(FocusDirection.Down) })
        Spacer(Modifier.height(Space.xl))
        LineField(vm.email, { vm.email = it.trim() }, "Почта", placeholder = "name@mail.ru", keyboardType = KeyboardType.Email, error = vm.err("email"), onIme = { focus.moveFocus(FocusDirection.Down) })
        Spacer(Modifier.height(Space.xl))
        LineField(vm.password, { vm.password = it }, "Пароль", password = true, imeAction = ImeAction.Done, error = vm.err("password"), onIme = { focus.clearFocus(); vm.submit(true) })
        Spacer(Modifier.height(8.dp))
        Text("Не меньше 8 символов, буквы и цифры", style = Calora.type.small, color = Calora.colors.inkMute)
        vm.error?.let { Spacer(Modifier.height(Space.xl)); ErrorBlock(it) }
        if (!vm.cloud) {
            Spacer(Modifier.height(Space.xl))
            NoteBlock("Облачная синхронизация не настроена в этой сборке — аккаунт будет локальным. Пароль хранится только в виде хэша.")
        }
        Box(Modifier.size(1.dp))
    }
}
