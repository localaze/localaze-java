package com.example.service

import com.example.localaze.Localaze
import org.slf4j.LoggerFactory
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component

/** A job, which has no request: each user's language is named with forLocale. */
@Component
class InboxDigest(private val localaze: Localaze, private val users: UserRepository) {

    private val log = LoggerFactory.getLogger(javaClass)

    @Scheduled(fixedDelayString = "\${digest.every}")
    fun send() = lines().forEach { log.info("Digest: {}", it) }

    // #region job
    fun lines(): List<String> = users.all().map { user ->
        "${user.id}: ${localaze.forLocale(user.language).inboxUnread(user.unread)}"
    }
    // #endregion job
}
