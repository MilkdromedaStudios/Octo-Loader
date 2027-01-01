package studios.milkdromeda.octo.transform.bridge;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * What an older class extends now, where the class it extended has become
 * something it cannot: an interface, or a class without the constructor or
 * the half of its work the older one was written for.
 */
@Retention(RetentionPolicy.CLASS)
@Target(ElementType.TYPE)
public @interface InPlaceOf {
    /** The superclass the older classes name. */
    String value();

    /** The class they get, when it is not the marked one. */
    String with() default "";

    /** An interface each of them gains, so that the class they get can call what they declare. */
    String as() default "";
}
