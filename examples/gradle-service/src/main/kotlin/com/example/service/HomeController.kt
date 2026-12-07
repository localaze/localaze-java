package com.example.service

import com.example.localaze.Localaze
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestHeader
import org.springframework.web.bind.annotation.RestController

// #region controller
@RestController
class HomeController(private val localaze: Localaze, private val users: UserRepository) {

    @GetMapping("/api/v1/home")
    fun home(@RequestHeader("X-User", required = false) userId: String?): String {
        val user = users.find(userId)
        return listOf(
            localaze.authWelcome(user.name),   // "Добро пожаловать, Ivan"
            localaze.inboxUnread(user.unread), // "У вас 21 сообщение"
            localaze.authSignOut(),            // "Выход"
        ).joinToString("\n")
    }
}
// #endregion controller
