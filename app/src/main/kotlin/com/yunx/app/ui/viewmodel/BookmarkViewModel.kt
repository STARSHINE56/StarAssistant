package com.yunx.app.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.yunx.app.data.db.BookmarkDao
import com.yunx.app.data.db.BookmarkEntity
import com.yunx.app.data.db.HistoryEntity
import com.yunx.app.ui.SnackbarController
import com.yunx.app.util.AppStrings
import com.xingchen.assistant.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * 网盘链接收藏 ViewModel：收藏列表（Room Flow → StateFlow）+ 分类合并 + CRUD。
 */
class BookmarkViewModel(private val dao: BookmarkDao) : ViewModel() {

    val bookmarks: StateFlow<List<BookmarkEntity>> = dao.observeAll()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    /** 已添加到主页快捷方式的收藏（主页下方网格） */
    val homeBookmarks: StateFlow<List<BookmarkEntity>> = dao.observeHomePinned()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    /** 分类列表：预置分类 + 数据库中已出现的自定义分类（去重，保持预置在前） */
    val categories: StateFlow<List<String>> = dao.observeCategories()
        .map { db -> (BookmarkEntity.PRESET_CATEGORIES + db).distinct() }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = BookmarkEntity.PRESET_CATEGORIES
        )

    fun addBookmark(
        link: String,
        title: String,
        platform: String,
        pwd: String,
        category: String
    ) {
        val trimmed = link.trim()
        if (trimmed.isBlank()) {
            SnackbarController.show("请输入网盘链接")
            return
        }
        viewModelScope.launch {
            dao.insert(
                BookmarkEntity(
                    link = trimmed,
                    title = title.trim(),
                    platform = platform,
                    pwd = pwd.trim(),
                    category = category.ifBlank { BookmarkEntity.DEFAULT_CATEGORY }
                )
            )
            SnackbarController.show("已收藏")
        }
    }

    /** 历史收藏复用同一张表，并以事务内资源判等避免重复或覆盖原收藏设置。 */
    fun addHistoryBookmark(entry: HistoryEntity, title: String, category: String) {
        if (entry.link.isBlank()) {
            SnackbarController.show(AppStrings.get(R.string.rs_history_bookmark_failed))
            return
        }
        viewModelScope.launch {
            try {
                dao.insertHistoryIfMissing(entry, title, category)
                SnackbarController.show(AppStrings.get(R.string.rs_history_bookmarked))
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                SnackbarController.show(AppStrings.get(R.string.rs_history_bookmark_failed))
            }
        }
    }

    fun updateCategory(id: Long, category: String) {
        val cat = category.ifBlank { BookmarkEntity.DEFAULT_CATEGORY }
        viewModelScope.launch {
            dao.updateCategory(id, cat)
            SnackbarController.show("已移动到「$cat」")
        }
    }

    fun delete(id: Long) {
        viewModelScope.launch {
            dao.delete(id)
            SnackbarController.show("已删除")
        }
    }

    /** 添加 / 移除主页快捷方式 */
    fun setHomePinned(id: Long, pinned: Boolean) {
        viewModelScope.launch {
            dao.updateHomePinned(id, pinned)
            SnackbarController.show(if (pinned) "已添加到主页" else "已从主页移除")
        }
    }

    /** 自定义主页快捷方式色块文字（空串 = 自动取标题前几个字） */
    fun setHomeLabel(id: Long, label: String) {
        viewModelScope.launch {
            dao.updateHomeLabel(id, label.trim())
            SnackbarController.show(if (label.isBlank()) "已恢复自动文字" else "已更新快捷方式文字")
        }
    }

    class Factory(private val dao: BookmarkDao) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            require(modelClass.isAssignableFrom(BookmarkViewModel::class.java))
            return BookmarkViewModel(dao) as T
        }
    }
}
