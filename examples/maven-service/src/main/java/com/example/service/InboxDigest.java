package com.example.service;

import com.example.localaze.Localaze;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** A job, which has no request: each user's language is named with forLocale. */
@Component
public class InboxDigest {

    private static final Logger log = LoggerFactory.getLogger(InboxDigest.class);

    private final Localaze localaze;
    private final UserRepository users;

    public InboxDigest(Localaze localaze, UserRepository users) {
        this.localaze = localaze;
        this.users = users;
    }

    @Scheduled(fixedDelayString = "${digest.every}")
    public void send() {
        lines().forEach(line -> log.info("Digest: {}", line));
    }

    // #region job
    List<String> lines() {
        return users.all().stream()
                .map(user -> user.id() + ": " + localaze.forLocale(user.language()).inboxUnread(user.unread()))
                .toList();
    }
    // #endregion job
}
