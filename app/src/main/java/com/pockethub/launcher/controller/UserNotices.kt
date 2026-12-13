package com.pockethub.launcher.controller

import com.pockethub.core.Failures
import com.pockethub.launcher.Toast
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The two ways PocketHub tells you something: a message that waits to be dismissed (failures that need attention)
 * and a toast that fades on its own (confirmations). Every controller reports through one shared instance.
 */
class UserNotices {
    private val mutableMessage = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = mutableMessage.asStateFlow()
    private val mutableToast = MutableStateFlow<Toast?>(null)
    val toast: StateFlow<Toast?> = mutableToast.asStateFlow()

    /** A failure or anything else that needs attention. */
    fun notify(text: String) { mutableMessage.value = text }

    /** A failure, worded for a person: network errors say what to check instead of showing socket text. */
    fun fail(error: Throwable, action: String) = notify(Failures.describe(error, action))

    fun dismissMessage() { mutableMessage.value = null }

    /** A confirmation that doesn't interrupt; use [notify] for failures. */
    fun inform(text: String) { mutableToast.value = Toast(text, (mutableToast.value?.id ?: 0) + 1) }

    fun dismissToast(id: Long) { if (mutableToast.value?.id == id) mutableToast.value = null }
}
