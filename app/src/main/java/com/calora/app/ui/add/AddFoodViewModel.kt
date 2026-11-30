package com.calora.app.ui.add

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.calora.app.AppContainer
import com.calora.app.data.db.DiaryEntryEntity
import com.calora.app.data.db.FoodEntity
import com.calora.app.data.db.FoodSource
import com.calora.app.data.db.Meal
import com.calora.app.data.db.RecentFood
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate

data class SearchUi(
    val query: String = "",
    val local: List<FoodEntity> = emptyList(),
    val online: List<FoodEntity> = emptyList(),
    val onlineLoading: Boolean = false,
    val onlineError: String? = null,
    val searchedOnline: Boolean = false,
)

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class AddFoodViewModel(private val c: AppContainer, private val userId: String, val date: LocalDate, initialMeal: Meal) : ViewModel() {
    val meal = MutableStateFlow(initialMeal)
    private val _search = MutableStateFlow(SearchUi())
    val search = _search.asStateFlow()
    private var job: Job? = null

    val recent: StateFlow<List<RecentFood>> = c.diary.observeRecent(userId).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val favorites: StateFlow<List<FoodEntity>> = c.foods.observeFavorites(userId).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val mine: StateFlow<List<FoodEntity>> = combine(c.foods.observeCustom(userId), c.recipes.observeAll(userId)) { custom, recipes ->
        val recipeFoods = recipes.mapNotNull { c.foods.byId(it.foodId) }
        recipeFoods + custom
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun onQuery(q: String) {
        _search.update { it.copy(query = q) }
        job?.cancel()
        job = viewModelScope.launch {
            if (q.isBlank()) { _search.value = SearchUi(); return@launch }
            delay(180)
            val local = c.foods.searchLocal(q, userId)
            _search.update { it.copy(local = local, online = emptyList(), onlineError = null, searchedOnline = false) }
            if (q.trim().length >= 3) {
                delay(350) // wait for the user to stop typing before hitting the network
                _search.update { it.copy(onlineLoading = true) }
                val (online, err) = c.foods.searchOnline(q)
                val localIds = local.map { it.id }.toSet()
                _search.update { it.copy(online = online.filter { o -> o.id !in localIds }, onlineError = err, onlineLoading = false, searchedOnline = true) }
            }
        }
    }

    fun retryOnline() = onQuery(_search.value.query)

    /** One-tap add with the food's usual portion. Returns the entry for undo. */
    fun quickAdd(food: FoodEntity, grams: Double = food.servingG, onDone: (DiaryEntryEntity) -> Unit) = viewModelScope.launch {
        onDone(c.diary.add(userId, date, meal.value, food, grams))
    }

    val sets = c.mealSets.observe(userId).map { l -> l.map(c.mealSets::decode) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun applySet(set: com.calora.app.data.repo.MealSet, onDone: (Int) -> Unit) = viewModelScope.launch {
        onDone(c.mealSets.apply(userId, set, date, meal.value))
    }

    fun deleteSet(set: com.calora.app.data.repo.MealSet) = viewModelScope.launch { c.mealSets.delete(set.entity.id) }

    fun quickAddRecent(r: RecentFood, onDone: (DiaryEntryEntity) -> Unit) = viewModelScope.launch {
        val f = c.foods.byId(r.foodId) ?: FoodEntity(
            id = r.foodId, userId = userId, name = r.name, brand = r.brand, kcal100 = r.kcal100, protein100 = r.protein100,
            fat100 = r.fat100, carbs100 = r.carbs100, source = FoodSource.CUSTOM, updatedAt = 0,
        )
        onDone(c.diary.add(userId, date, meal.value, f, r.lastGrams))
    }

    fun undo(e: DiaryEntryEntity) = viewModelScope.launch { c.diary.delete(e) }
}
