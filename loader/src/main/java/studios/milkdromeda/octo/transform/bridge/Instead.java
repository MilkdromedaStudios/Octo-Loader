package studios.milkdromeda.octo.transform.bridge;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a static method that does what a member the game dropped did.
 *
 * <p>Read from the class file by {@link GameBridges}, never at run time. The
 * method takes what the member took, the receiver first when it had one, and
 * answers what it answered; a constructor's answers the object.
 */
@Retention(RetentionPolicy.CLASS)
@Target(ElementType.METHOD)
public @interface Instead {
    /**
     * The members it answers for, as {@code owner/Class.name} in the names of
     * the release Octo bridges from ({@code <init>} for a constructor). A
     * field named {@code *} is every field of its class the game no longer
     * has: the method is given the field's name, and its descriptor when it
     * takes two strings.
     */
    String[] value();

    /** What is done with the member. */
    Kind kind() default Kind.CALL;

    /**
     * The member's own descriptor, when the method's does not spell it: a
     * parameter typed more loosely here than the game typed it. {@code (*}
     * starts one whose first parameter is the class the member is in, for a
     * method that answers for several.
     */
    String descriptor() default "";

    /**
     * Whether it answers even where the game has the member still: one whose
     * name was taken over by something else. Only for mods from before 26.1,
     * which are older than every such change Octo bridges.
     */
    boolean always() default false;

    /**
     * Only for mods made for a Minecraft older than this, whatever the game has
     * by that name and descriptor: what it answers was another thing then,
     * which neither tells. {@code "1.20.2"}, say, for the calls that answered
     * a recipe and have answered a recipe's holder since.
     */
    String before() default "";

    /** {@code SUPER} is the call an override makes to what it overrides. */
    enum Kind {
        CALL, READ, WRITE, SUPER
    }
}
