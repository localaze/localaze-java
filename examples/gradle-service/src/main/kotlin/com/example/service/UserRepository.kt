package com.example.service

import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository

/** A row of the app_user table. [language] is as the service stores it, such as AZ or RUS; null when never chosen. */
data class User(val id: String, val name: String, val language: String?, val unread: Int) {
    companion object {
        val GUEST = User("guest", "Guest", null, 0)
    }
}

@Repository
class UserRepository(private val jdbc: JdbcClient) {

    fun find(id: String?): User =
        id?.let {
            jdbc.sql("select id, name, language, unread from app_user where id = ?").param(it)
                .query(User::class.java).optional().orElse(null)
        } ?: User.GUEST

    /** The stored language, or null: for the request's language chain. */
    fun language(id: String?): String? = find(id).language

    fun all(): List<User> =
        jdbc.sql("select id, name, language, unread from app_user order by id").query(User::class.java).list()
            .filterNotNull()
}
