package net.minecraft.world.level.levelgen.feature.configurations;

import net.minecraft.world.level.levelgen.feature.Feature;

import java.util.stream.Stream;

/** The settings a feature was given apart from itself. */
public interface FeatureConfiguration {
    NoneFeatureConfiguration NONE = NoneFeatureConfiguration.INSTANCE;

    default Stream<Feature> getFeatures() {
        return Stream.empty();
    }
}
