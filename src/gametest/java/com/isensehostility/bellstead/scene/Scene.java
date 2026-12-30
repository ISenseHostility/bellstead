package com.isensehostility.bellstead.scene;

import java.util.function.Consumer;

/** A small built situation with real villagers, and what should come of it within this many ticks. */
public record Scene(String name, int maxTicks, Consumer<Stage> play) {
}
