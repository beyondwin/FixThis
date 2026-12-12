package io.github.beyondwin.fixthis.gradle

import org.gradle.api.model.ObjectFactory
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import javax.inject.Inject

abstract class FixThisExtension @Inject constructor(
    objects: ObjectFactory,
) {
    val enabled: Property<Boolean> =
        objects.property(Boolean::class.java).convention(true)

    val runtimeVersion: Property<String> =
        objects.property(String::class.java).convention(DefaultFixThisRuntimeVersion)

    val addDebugRuntime: Property<Boolean> =
        objects.property(Boolean::class.java).convention(true)

    val generateSourceIndex: Property<Boolean> =
        objects.property(Boolean::class.java).convention(true)

    val generateProjectMetadata: Property<Boolean> =
        objects.property(Boolean::class.java).convention(true)

    /** Disables debug sidekick screenshot capture when false, even without project metadata. */
    val includeScreenshots: Property<Boolean> =
        objects.property(Boolean::class.java).convention(true)

    /** Build metadata only. The sidekick always redacts editable text. */
    val redactEditableText: Property<Boolean> =
        objects.property(Boolean::class.java).convention(true)

    val testTagConventionPatterns: ListProperty<String> =
        objects.listProperty(String::class.java).convention(emptyList())
}

internal val DefaultFixThisRuntimeVersion: String
    get() = FixThisRelease.VERSION
