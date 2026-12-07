package com.example.service;

/**
 * A row of the app_user table.
 *
 * @param language the language as the service stores it, such as AZ or RUS; null when the user never chose
 */
public record User(String id, String name, String language, int unread) {

    static final User GUEST = new User("guest", "Guest", null, 0);
}
