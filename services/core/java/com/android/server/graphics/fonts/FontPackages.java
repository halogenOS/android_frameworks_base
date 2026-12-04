/*
 * SPDX-FileCopyrightText: The halogenOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.server.graphics.fonts;

import android.annotation.NonNull;
import android.annotation.Nullable;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.res.Resources;
import android.text.FontConfig;
import android.util.Slog;

import com.android.server.fontstores.FontConfigs;
import com.android.server.fontstores.FontSizeAdjust;
import com.android.server.fontstores.FontSizeReference;
import com.android.server.fontstores.MeasuredFont;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * The font packages preinstalled on the system image.
 *
 * <p>A font package is a resource-only package that declares the manifest property
 * {@link #PROPERTY_FONT_PACKAGE} and stores its font files, {@code .ttf} or {@code .otf},
 * directly under {@code assets/fonts/}. Its fonts form one font family named after the package,
 * found by every app in the system font map. The font map lists the font files copied by
 * {@link FontPackageCopies}.
 *
 * <p>A font package may name the font families of an earlier release that it replaces, through
 * the manifest property {@link #PROPERTY_REPLACES_FAMILIES}.
 */
final class FontPackages {
    private static final String TAG = "FontPackages";

    /**
     * The manifest property, on the application element, that marks a font package.
     * custom_font_package_defaults in data/fonts/packages/Android.bp adds it to every font package.
     */
    static final String PROPERTY_FONT_PACKAGE = "custom.font.FONT_PACKAGE";

    /**
     * The manifest property, on the application element, that names a string array resource of
     * the font package: the names of the font families of an earlier release that the package
     * replaces.
     */
    static final String PROPERTY_REPLACES_FAMILIES = "custom.font.REPLACES_FAMILIES";

    /** Locked by {@link #load}, so that two calls never write the same copy at once. */
    private static final Object sLoadLock = new Object();

    static final FontPackages EMPTY =
            new FontPackages(Collections.emptyMap(), Collections.emptyMap());

    private record FontPackage(ApplicationInfo info, List<MeasuredFont> fonts) {}

    /** Sorted by font family name, which is the package name. */
    private final Map<String, FontPackage> mPackages;

    /** The font family of a font package by the name of the earlier font family it replaces. */
    private final Map<String, String> mFamilyByReplacedFamily;

    private FontPackages(Map<String, FontPackage> packages,
            Map<String, String> familyByReplacedFamily) {
        mPackages = packages;
        mFamilyByReplacedFamily = familyByReplacedFamily;
    }

    /**
     * Finds the font packages on the system image, copies their fonts out of their APKs unless
     * the same fonts were already copied, and reads them. A package with a font that cannot be
     * copied or read is skipped as a whole. The copies made from skipped or missing packages are
     * deleted, so that the next boot copies them again.
     */
    static @NonNull FontPackages load(@NonNull PackageManager pm) {
        synchronized (sLoadLock) {
            final Map<String, FontPackage> packages = new TreeMap<>();
            final Set<File> keptCopyDirs = new HashSet<>();
            for (PackageManager.Property property : pm.queryApplicationProperty(
                    PROPERTY_FONT_PACKAGE)) {
                final String packageName = property.getPackageName();
                try {
                    // The factory version, so that the fonts come from the system image.
                    // getApplicationInfo does not apply MATCH_FACTORY_ONLY, getPackageInfo does.
                    final ApplicationInfo info = pm.getPackageInfo(packageName,
                            PackageManager.PackageInfoFlags.of(PackageManager.MATCH_FACTORY_ONLY))
                            .applicationInfo;
                    final FontPackageCopies.Copy copy =
                            FontPackageCopies.copyFonts(packageName, info.sourceDir);
                    packages.put(packageName, new FontPackage(info, readFonts(copy.fontFiles())));
                    keptCopyDirs.add(copy.dir());
                } catch (PackageManager.NameNotFoundException e) {
                    Slog.w(TAG, "Ignoring font package missing from the system image: "
                            + packageName);
                } catch (IOException e) {
                    Slog.e(TAG, "Skipping font package whose fonts cannot be used: " + packageName,
                            e);
                }
            }
            FontPackageCopies.deleteCopiesExcept(keptCopyDirs);
            return new FontPackages(Collections.unmodifiableMap(packages),
                    Collections.unmodifiableMap(readReplacedFamilies(pm, packages)));
        }
    }

    /**
     * Maps each earlier font family that a font package of {@code packages} replaces to the font
     * family of that package. When two packages replace the same family, the first by name keeps
     * it.
     */
    private static Map<String, String> readReplacedFamilies(@NonNull PackageManager pm,
            @NonNull Map<String, FontPackage> packages) {
        final Map<String, PackageManager.Property> propertyByPackage = new HashMap<>();
        for (PackageManager.Property property : pm.queryApplicationProperty(
                PROPERTY_REPLACES_FAMILIES)) {
            propertyByPackage.put(property.getPackageName(), property);
        }
        final Map<String, String> familyByReplacedFamily = new HashMap<>();
        packages.forEach((family, fontPackage) -> {
            final PackageManager.Property property =
                    propertyByPackage.get(fontPackage.info().packageName);
            if (property == null) {
                return;
            }
            for (String replacedFamily : readStringArray(pm, fontPackage.info(), property)) {
                final String earlierReplacement =
                        familyByReplacedFamily.putIfAbsent(replacedFamily, family);
                if (earlierReplacement != null) {
                    Slog.e(TAG, "Font family " + replacedFamily + " is replaced by "
                            + earlierReplacement + ", not also by " + family);
                }
            }
        });
        return familyByReplacedFamily;
    }

    /**
     * The string array resource that {@code property} names, read from the package of
     * {@code info}, or nothing when it names none.
     */
    private static List<String> readStringArray(@NonNull PackageManager pm,
            @NonNull ApplicationInfo info, @NonNull PackageManager.Property property) {
        if (!property.isResourceId()) {
            Slog.e(TAG, "Ignoring " + property.getName() + " of " + info.packageName
                    + ", as it names no string array resource");
            return List.of();
        }
        try {
            return Arrays.asList(pm.getResourcesForApplication(info)
                    .getStringArray(property.getResourceId()));
        } catch (PackageManager.NameNotFoundException | Resources.NotFoundException e) {
            Slog.e(TAG, "Ignoring " + property.getName() + " of " + info.packageName
                    + ", as its string array cannot be read", e);
            return List.of();
        }
    }

    private static List<MeasuredFont> readFonts(List<File> fontFiles) throws IOException {
        final List<MeasuredFont> fonts = new ArrayList<>();
        for (File fontFile : fontFiles) {
            fonts.add(OtfFontFileParser.readFontFile(fontFile).getMeasuredFont());
        }
        return fonts;
    }

    boolean isEmpty() {
        return mPackages.isEmpty();
    }

    /** Whether a font package has the font family {@code familyName}. */
    boolean contains(@NonNull String familyName) {
        return mPackages.containsKey(familyName);
    }

    /**
     * The font family of the font package that replaces the font family {@code earlierFamilyName}
     * of an earlier release, or null when no font package replaces it.
     */
    @Nullable String getReplacement(@NonNull String earlierFamilyName) {
        return mFamilyByReplacedFamily.get(earlierFamilyName);
    }

    /** The font family names, which are the package names. */
    @NonNull Set<String> getFamilyNames() {
        return mPackages.keySet();
    }

    /**
     * Maps the name of each font family to the label of the font package that provides it, in the
     * current locale.
     */
    @NonNull Map<String, String> getDisplayNames(@NonNull PackageManager pm) {
        final Map<String, String> displayNames = new TreeMap<>();
        mPackages.forEach((name, fontPackage) ->
                displayNames.put(name, pm.getApplicationLabel(fontPackage.info()).toString()));
        return displayNames;
    }

    /**
     * Returns {@code config} with one font family added for each font package, scaled to the
     * reference font of {@code sizeReference} in {@code config}. A font package replaces the font
     * family of {@code config} that has the same name.
     */
    @NonNull FontConfig addFamiliesTo(@NonNull FontConfig config,
            @NonNull FontSizeReference sizeReference) {
        final FontSizeAdjust sizeAdjust = sizeReference.adjustFor(config);
        return FontConfigs.withNamedFamilies(config, mPackages.entrySet().stream()
                .map(entry -> FontConfigs.namedFamilyListOf(entry.getKey(),
                        sizeAdjust.applyTo(entry.getValue().fonts())))
                .toList());
    }
}
