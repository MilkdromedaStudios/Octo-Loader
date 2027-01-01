package studios.milkdromeda.octo.transform.bridge;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a static method that answers what to pass for a parameter of its
 * result's type that a member did not take before.
 *
 * <p>Its own parameters, when it has any, are given the first values of their
 * types the member was called with, each once.
 *
 * <p>With a class named, it does so only for that class's members: a number
 * means something else to every method that takes one.
 */
@Retention(RetentionPolicy.CLASS)
@Target(ElementType.METHOD)
public @interface Supplies {
    /** The class whose members it is for, or nothing for every one. */
    String value() default "";
}
