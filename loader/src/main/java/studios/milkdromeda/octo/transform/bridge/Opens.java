package studios.milkdromeda.octo.transform.bridge;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Members of the game older mods reach that are closed in the form they have
 * now, as {@code owner/Class.name} in the running game's names.
 */
@Retention(RetentionPolicy.CLASS)
@Target(ElementType.TYPE)
public @interface Opens {
    String[] value();
}
