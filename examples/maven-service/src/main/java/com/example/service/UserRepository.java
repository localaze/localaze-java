package com.example.service;

import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class UserRepository {

    private final JdbcClient jdbc;

    public UserRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public User find(String id) {
        if (id == null) return User.GUEST;
        return jdbc.sql("select id, name, language, unread from app_user where id = ?").param(id)
                .query(User.class).optional().orElse(User.GUEST);
    }

    /** The stored language, or null: for the request's language chain. */
    public String language(String id) {
        return find(id).language();
    }

    public List<User> all() {
        return jdbc.sql("select id, name, language, unread from app_user order by id").query(User.class).list();
    }
}
