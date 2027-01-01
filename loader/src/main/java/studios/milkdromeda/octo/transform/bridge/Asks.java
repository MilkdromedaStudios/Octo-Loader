package studios.milkdromeda.octo.transform.bridge;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a static method a game method asks before it does its work, for
 * things older mods have that the game has no place for.
 *
 * <p>It takes what the game's method takes, the receiver first when it has
 * one. An answer that is not {@code null} is the game method's own; one with a
 * primitive result answers the boxed form.
 */
@Retention(RetentionPolicy.CLASS)
@Target(ElementType.METHOD)
public @interface Asks {
    /** The game's method, as {@code owner/Class.name(parameters)result} in the running game's names. */
    String value();

    /**
     * Whether it is asked once the game's method is done instead, for what has
     * to come after the game's own: it takes the method's answer last, when
     * there is one, and answers what to give in its place.
     */
    boolean after() default false;

    /**
     * Which of the arguments it takes, counted from nothing with the receiver
     * first, its answer is put in the place of: the game's method then goes on
     * with that. For a mod's say in how hard something hits.
     */
    int changes() default -1;
}
