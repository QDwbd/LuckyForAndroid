package lucky

import lucky.common.log.Log
import lucky.core.model.RulePage
import lucky.design.R
import lucky.design.RulesDesign
import lucky.util.withLucky
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select

class RulesActivity : BaseActivity<RulesDesign>() {
    private var keyword = ""
    private var loaded = 0
    private var loading = false

    override suspend fun main() {
        val design = RulesDesign(this)
        setContentDesign(design)

        launch { design.load(append = false) }

        while (isActive) {
            select<Unit> {
                events.onReceive {
                    when (it) {
                        Event.LuckyStart, Event.LuckyStop ->
                            launch { design.load(append = false) }
                        else -> Unit
                    }
                }
                design.requests.onReceive {
                    when (it) {
                        is RulesDesign.Request.Search -> {
                            keyword = it.keyword
                            launch { design.load(append = false) }
                        }
                        RulesDesign.Request.LoadMore ->
                            launch { design.load(append = true) }
                    }
                }
            }
        }
    }

    private suspend fun RulesDesign.load(append: Boolean) {
        if (loading) return

        if (!luckyRunning) {
            loaded = 0
            setMessage(getString(R.string.rules_not_running))
            return
        }

        if (!append) {
            loaded = 0
        }

        loading = true
        try {
            val offset = loaded
            val json = withLucky { queryRules(keyword, offset, PAGE_SIZE) }
            val page = JSON.decodeFromString(RulePage.serializer(), json)

            if (page.total == 0) {
                loaded = 0
                setMessage(getString(R.string.rules_empty))
                return
            }

            loaded = offset + page.rules.size
            setRules(
                items = page.rules,
                total = page.total,
                append = append,
                startIndex = offset,
                hasMore = page.rules.isNotEmpty() && loaded < page.total,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("Query rules: $e", e)
            if (!append) {
                setMessage(getString(R.string.rules_not_running))
            }
        } finally {
            loading = false
        }
    }

    companion object {
        private const val PAGE_SIZE = 100
    }
}
