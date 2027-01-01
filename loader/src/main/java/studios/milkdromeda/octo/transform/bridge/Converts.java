package studios.milkdromeda.octo.transform.bridge;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a static method of one parameter that makes what the game wants now of
 * what it wanted before, or the other way round. {@link ReleaseBridge} puts
 * it wherever a member is still there and only takes or answers the other.
 */
@Retention(RetentionPolicy.CLASS)
@Target(ElementType.METHOD)
public @interface Converts {
}
