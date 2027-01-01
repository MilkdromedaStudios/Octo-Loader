package studios.milkdromeda.octo.transform.bridge;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks an interface whose one abstract method is the old form of a method
 * mods override, when the game's form cannot be worked out from it.
 *
 * <p>A class that declares the method, and is the kind of class named, gains
 * the interface; each static method of the interface that takes the interface
 * first becomes a method of the class, which is how the game reaches the
 * mod's.
 */
@Retention(RetentionPolicy.CLASS)
@Target(ElementType.TYPE)
public @interface Overridden {
    /** The game class the method was of. */
    String value();
}
