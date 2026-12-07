package com.example.app;

import com.example.app.localaze.Localaze;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** A service as a team would write it: the generated type injected, nothing named but the class. */
@SpringBootConfiguration
@EnableAutoConfiguration
@Import(SampleApp.Greetings.class)
public class SampleApp {

    @RestController
    public static class Greetings {

        private final Localaze localaze;

        public Greetings(Localaze localaze) {
            this.localaze = localaze;
        }

        @GetMapping("/welcome")
        public String welcome() {
            return localaze.authWelcome("Ayan");
        }

        @GetMapping("/sign-out")
        public String signOut() {
            return localaze.authSignOut();
        }

        /** What Spring thinks the language is, and what Localaze rendered. */
        @GetMapping("/locale")
        public String locale() {
            String text = localaze.authSignOut();
            return LocaleContextHolder.getLocale().toLanguageTag() + " " + text;
        }

        @GetMapping("/twice")
        public String twice() {
            return localaze.authSignOut() + " / " + localaze.inboxUnread(2);
        }

        @GetMapping("/plain")
        public String plain() {
            return "ok";
        }
    }
}
