package dev.sharpy.localaze.spring;

import dev.sharpy.localaze.server.LocalazeFetchStatus;
import java.util.function.Consumer;

/** Told the outcome of every check for updates. The metrics are one. */
interface RefreshListener extends Consumer<LocalazeFetchStatus> {}
