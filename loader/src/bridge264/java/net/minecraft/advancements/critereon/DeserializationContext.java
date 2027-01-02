package net.minecraft.advancements.critereon;

import net.minecraft.resources.Identifier;

/** What an advancement's criteria were read with, when they read themselves. */
public class DeserializationContext {
    private final Identifier id;

    public DeserializationContext(Identifier id) {
        this.id = id;
    }

    public Identifier getAdvancementId() {
        return id;
    }
}
