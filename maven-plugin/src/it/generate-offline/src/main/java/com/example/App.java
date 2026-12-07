package com.example;

import com.example.localaze.Localaze;
import dev.sharpy.localaze.server.LocalazeConfig;
import dev.sharpy.localaze.server.LocalazeGenerated;
import dev.sharpy.localaze.server.LocalazeRuntime;

public final class App {
    public static void main(String[] args) {
        LocalazeConfig config = LocalazeConfig.builder("k").refresh(false)
                .onDiagnostic((message, error) -> System.out.println("diagnostic=" + message)).build();
        try (LocalazeRuntime runtime = LocalazeRuntime.create(Localaze.RELEASE, config)) {
            Localaze t = Localaze.of(runtime);
            System.out.println(t.forLocale("az").authWelcome("Ayan"));
            System.out.println("ru-ok=" + t.forLocale("ru_RU").inboxUnread(21)
                    .equals("У вас 21 сообщение"));
            System.out.println("registrations=" + LocalazeGenerated.find(App.class.getClassLoader()).size());
        }
    }
}
