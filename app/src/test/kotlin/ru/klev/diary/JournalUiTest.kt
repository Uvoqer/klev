package ru.klev.diary

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ru-rRU-w390dp-h840dp")
class JournalUiTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    private fun waitFor(label: String) {
        ui.waitUntil(15000) { ui.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun paletteAndDraftSurviveRecreation() {
        waitFor("＋  Добавить рыбалку")
        ui.onNodeWithText("＋  Добавить рыбалку").performClick()
        ui.onNodeWithText("Место рыбалки *").performTextInput("Озеро")
        ui.onNodeWithText("＋  Добавить улов").performScrollTo().performClick()
        val custom = ui.onNodeWithContentDescription("Свой цвет")
        custom.performScrollTo().performTouchInput { longClick() }
        ui.onNodeWithText("Готово").performClick()
        custom.performScrollTo().performClick()
        ui.onNodeWithText("Яркость").assertExists()
        ui.onNodeWithText("Отмена").performClick()
        ui.activityRule.scenario.recreate()
        waitFor("Сохранить")
        ui.onNodeWithText("Озеро").performScrollTo().assertExists()
        ui.onNodeWithContentDescription("Свой цвет").performScrollTo().assertExists()
    }

    @Test fun cancelDeletionAndKeepDataAfterRestart() {
        waitFor("＋  Добавить рыбалку")
        ui.onNodeWithText("＋  Добавить рыбалку").performClick()
        ui.onNodeWithText("Место рыбалки *").performTextInput("Пруд")
        ui.onNodeWithText("Сохранить").performClick()
        waitFor("На рыбалке")
        ui.onNodeWithText("Пруд").performTouchInput { swipeLeft() }
        waitFor("Удалить")
        ui.onNodeWithText("Удалить рыбалку?").assertDoesNotExist()
        ui.onNodeWithText("Удалить").performClick()
        waitFor("Удалить рыбалку?")
        ui.onNodeWithText("Отмена").performClick()
        ui.activityRule.scenario.recreate()
        waitFor("Пруд")
        ui.onNodeWithText("Пруд").performTouchInput { swipeLeft() }
        waitFor("Удалить")
        ui.onNodeWithText("Удалить рыбалку?").assertDoesNotExist()
        ui.onNodeWithText("Удалить").performClick()
        waitFor("Удалить рыбалку?")
        ui.onAllNodesWithText("Удалить").onLast().performClick()
        waitFor("Первая рыбалка")
    }

    @Test fun confirmedDeletionRecalculatesTotalsForRemainingTrips() {
        fun record(button: String, place: String, species: String, grams: String) {
            waitFor(button)
            ui.onNodeWithText(button).performClick()
            ui.onNodeWithText("Место рыбалки *").performTextInput(place)
            ui.onNodeWithText("＋  Добавить улов").performScrollTo().performClick()
            ui.onNodeWithText("Вид рыбы *").performScrollTo().performTextInput(species)
            ui.onNodeWithText("Общий вес, г").performScrollTo().performTextInput(grams)
            ui.onNodeWithText("Сохранить").performClick()
            waitFor("＋  Рыбалка")
        }
        fun requestDeletion() {
            ui.onNodeWithText("Пруд").performScrollTo().performTouchInput { swipeLeft() }
            waitFor("Удалить")
            ui.onNodeWithText("Удалить").performClick()
            waitFor("Удалить рыбалку?")
        }
        fun checkTotals(grams: String, count: String) {
            ui.onNodeWithText("Статистика").performClick()
            ui.onNodeWithText(grams).performScrollTo().assertIsDisplayed()
            ui.onNodeWithText("Всего поймано").performScrollTo().assertIsDisplayed()
            ui.onAllNodesWithText(count).onFirst().assertIsDisplayed()
        }

        record("＋  Добавить рыбалку", "Пруд", "Окунь", "350")
        record("＋  Рыбалка", "Река", "Лещ", "200")
        checkTotals("550 г", "2 шт.")
        ui.onNodeWithText("Дневник").performClick()
        requestDeletion()
        ui.onNodeWithText("Отмена").performClick()
        checkTotals("550 г", "2 шт.")
        ui.onNodeWithText("Дневник").performClick()
        requestDeletion()
        ui.onAllNodesWithText("Удалить").onLast().performClick()
        ui.waitUntil(15000) { ui.onAllNodesWithText("Пруд").fetchSemanticsNodes().isEmpty() }
        waitFor("Рыбалка удалена")
        ui.mainClock.advanceTimeBy(6000)
        checkTotals("200 г", "1 шт.")
    }

    @Test fun createTripAndCheckSections() {
        waitFor("＋  Добавить рыбалку")
        ui.onNodeWithText("＋  Добавить рыбалку").performClick()
        ui.onNodeWithText("Место рыбалки *").performTextInput("Шарташ")
        ui.onNodeWithText("＋  Добавить улов").performScrollTo().performClick()
        ui.onNodeWithText("Вид рыбы *").performScrollTo().performTextInput("Окунь")
        ui.onNodeWithText("Общий вес, г").performScrollTo().performTextInput("350")
        ui.onNodeWithText("Приманка или наживка").performScrollTo().performTextInput("Блесна")
        ui.onNodeWithText("Сохранить").performClick()
        waitFor("Окунь × 1")
        ui.onNodeWithText("Шарташ").assertExists()
        ui.onNodeWithText("Статистика").performClick()
        ui.onNodeWithText("350 г").assertExists()
        ui.onNodeWithText("Блесна").assertExists()
        ui.onNodeWithText("Альбом").performClick()
        ui.onNodeWithText("Окунь").performClick()
        ui.onNodeWithText("Личный рекорд  ·  350 г").assertExists()
        ui.onNodeWithText("К рыбалке").performClick()
        ui.onNodeWithText("Моя рыбалка").assertExists()
        ui.onNodeWithText("Назад").performClick()
        ui.onNodeWithText("Места").performClick()
        ui.onNodeWithText("Шарташ").performClick()
        ui.onNodeWithText("Окунь × 1").assertExists()
        ui.onNodeWithText("Поделиться").performScrollTo().performClick()
        ui.onNodeWithText("Отчёт о рыбалке").assertExists()
        ui.onNodeWithText("Назад").performClick()
        ui.onNodeWithText("Снова сюда").performScrollTo().performClick()
        ui.onNodeWithText("Новая рыбалка").assertExists()
        ui.onNodeWithText("Шарташ").assertExists()
        ui.onNodeWithText("Можно сохранить и без улова.").assertExists()
        ui.onNodeWithText("Назад").performClick()
        ui.onNode(hasSetTextAction()).performTextInput("карась")
        ui.onNodeWithText("Нет совпадений. Попробуйте другое слово.").assertExists()
        ui.onNodeWithText("Сброс").performClick()
        ui.onNodeWithText("Окунь × 1").assertExists()
    }
}
