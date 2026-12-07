package com.example.service;

import com.example.localaze.Localaze;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

// #region controller
@RestController
public class HomeController {

    private final Localaze localaze;
    private final UserRepository users;

    public HomeController(Localaze localaze, UserRepository users) {
        this.localaze = localaze;
        this.users = users;
    }

    @GetMapping("/api/v1/home")
    public String home(@RequestHeader(name = "X-User", required = false) String userId) {
        User user = users.find(userId);
        return String.join("\n",
                localaze.authWelcome(user.name()),   // "Добро пожаловать, Ivan"
                localaze.inboxUnread(user.unread()), // "У вас 21 сообщение"
                localaze.authSignOut());             // "Выход"
    }
}
// #endregion controller
