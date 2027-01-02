package studios.milkdromeda.octo.transform.bridge;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Has one of the game's own constants pass through here as the game sets it:
 * the method takes what the game made and answers what is kept in its place.
 */
@Retention(RetentionPolicy.CLASS)
@Target(ElementType.METHOD)
public @interface Wraps {
    /** The static field, as {@code owner/Class.name} in the running game's names. */
    String value();
}
