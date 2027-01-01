package net.minecraft.commands.synchronization;

import com.google.gson.JsonObject;
import com.mojang.brigadier.arguments.ArgumentType;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.network.FriendlyByteBuf;

/** How a mod's kind of command argument is told to a client, in the form mods write it. */
public interface ArgumentTypeInfo<A extends ArgumentType<?>, T extends ArgumentTypeInfo.Template<A>> {
    void serializeToNetwork(T template, FriendlyByteBuf out);

    T deserializeFromNetwork(FriendlyByteBuf in);

    void serializeToJson(T template, JsonObject out);

    T unpack(A argument);

    /** An argument without the game's registries in it yet. */
    interface Template<A extends ArgumentType<?>> {
        A instantiate(CommandBuildContext context);

        ArgumentTypeInfo<A, ?> type();
    }
}
