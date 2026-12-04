/*
 * Copyright (C) 2020 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.server.graphics.fonts;

import android.Manifest;
import android.annotation.NonNull;
import android.annotation.Nullable;
import android.annotation.RequiresPermission;
import android.app.ActivityManagerInternal;
import android.content.Context;
import android.graphics.Typeface;
import android.graphics.fonts.FontFamily;
import android.graphics.fonts.FontManager;
import android.graphics.fonts.FontUpdateRequest;
import android.graphics.fonts.SystemFonts;
import android.os.Build;
import android.os.ServiceSpecificException;
import android.os.ParcelFileDescriptor;
import android.os.ResultReceiver;
import android.os.SharedMemory;
import android.os.ShellCallback;
import android.system.ErrnoException;
import android.text.FontConfig;
import android.util.AndroidException;
import android.util.ArrayMap;
import android.util.AtomicFile;
import android.util.IndentingPrintWriter;
import android.util.Log;
import android.util.Slog;

import com.android.internal.R;
import com.android.internal.annotations.GuardedBy;
import com.android.internal.graphics.fonts.IFontManager;
import com.android.internal.os.BackgroundThread;
import com.android.internal.security.VerityUtils;
import com.android.internal.util.DumpUtils;
import com.android.internal.util.Preconditions;
import com.android.server.LocalServices;
import com.android.server.SystemServerInitThreadPool;
import com.android.server.om.OverlayManagerInternal;
import com.android.server.pm.UserManagerInternal;
import com.android.server.SystemService;
import com.android.server.fontselection.EarlierReleaseFontChoices;
import com.android.server.fontselection.FontSelectionService;
import com.android.server.fontselection.FontUseCaseResources;
import com.android.server.fontselection.StoredFontSelection;
import com.android.server.fontstores.FontFileRefusal;
import com.android.server.fontstores.FontFileStaging;
import com.android.server.fontstores.InstallResult;
import com.android.server.fontstores.FontSizeReference;
import com.android.server.fontstores.InstalledFontStore;
import com.android.server.fontstores.StagedFonts;
import com.android.text.flags.Flags;

import org.xmlpull.v1.XmlPullParserException;

import java.io.File;
import java.io.FileDescriptor;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintWriter;
import java.nio.ByteBuffer;
import java.nio.DirectByteBuffer;
import java.nio.NioUtils;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;

import custom.graphics.fonts.FontSelection;
import custom.graphics.fonts.FontUseCase;
import custom.graphics.fonts.IFontSelectionManager;

/** A service for managing system fonts. */
public final class FontManagerService extends IFontManager.Stub {
    private static final String TAG = "FontManagerService";

    private static final String FONT_FILES_DIR = "/data/fonts/files";
    private static final String CONFIG_XML_FILE = "/data/fonts/config/config.xml";
    private static final String INSTALLED_FONTS_DIR = "/data/fonts/installed";

    /** The font packages on the system image, found at boot. */
    @NonNull
    private volatile FontPackages mFontPackages = FontPackages.EMPTY;

    /** The default font package of each use case that configures one. */
    @NonNull
    private final Map<FontUseCase.Kind, String> mConfiguredDefaultFamilies;

    @NonNull
    private final StoredFontSelection mStoredFontSelection;

    @NonNull
    private volatile EarlierReleaseFontChoices mEarlierReleaseFontChoices =
            EarlierReleaseFontChoices.EMPTY;

    @android.annotation.EnforcePermission(android.Manifest.permission.UPDATE_FONTS)
    @RequiresPermission(Manifest.permission.UPDATE_FONTS)
    @Override
    public FontConfig getFontConfig() {
        super.getFontConfig_enforcePermission();

        return getSystemFontConfig();
    }

    @RequiresPermission(Manifest.permission.UPDATE_FONTS)
    @Override
    public int updateFontFamily(@NonNull List<FontUpdateRequest> requests, int baseVersion) {
        try {
            Preconditions.checkArgumentNonnegative(baseVersion);
            Objects.requireNonNull(requests);
            getContext().enforceCallingPermission(Manifest.permission.UPDATE_FONTS,
                    "UPDATE_FONTS permission required.");
            try {
                update(baseVersion, requests);
                return FontManager.RESULT_SUCCESS;
            } catch (SystemFontException e) {
                Slog.e(TAG, "Failed to update font family", e);
                return e.getErrorCode();
            }
        } finally {
            closeFileDescriptors(requests);
        }
    }

    @RequiresPermission(Manifest.permission.UPDATE_FONTS)
    @Override
    public int updateFontFallbacks(@NonNull List<FontUpdateRequest> fallbackRequests) {
        try {
            Objects.requireNonNull(fallbackRequests);
            getContext().enforceCallingPermission(Manifest.permission.UPDATE_FONTS,
                    "UPDATE_FONTS permission required.");
            try {
                updateFallbacks(fallbackRequests);
                return FontManager.RESULT_SUCCESS;
            } catch (SystemFontException e) {
                Slog.e(TAG, "Failed to update font fallbacks", e);
                return e.getErrorCode();
            }
        } finally {
            closeFileDescriptors(fallbackRequests);
        }
    }

    @android.annotation.EnforcePermission(android.Manifest.permission.INSTALL_CUSTOM_FONTS)
    @Override
    public int removeCustomFontFamily(@NonNull String familyName) {
        super.removeCustomFontFamily_enforcePermission();
        if (mFontPackages.contains(familyName)) {
            Slog.w(TAG, "Cannot remove a font family that comes from a font package: "
                    + familyName);
            return FontManager.RESULT_ERROR_INVALID_FONT_NAME;
        }
        synchronized (mUpdatableFontDirLock) {
            try {
                if (!mInstalledFonts.remove(familyName)) {
                    Slog.e(TAG, "Custom font family not installed: " + familyName);
                    return FontManager.RESULT_ERROR_FONT_NOT_FOUND;
                }
            } catch (IOException e) {
                Slog.e(TAG, "Failed to remove custom font family " + familyName, e);
                return FontManager.RESULT_ERROR_FAILED_TO_WRITE_FONT_FILE;
            }
            updateSerializedFontMap();
            mUserFontOverlays.applyFontForStartedUsers();
        }
        return FontManager.RESULT_SUCCESS;
    }

    @android.annotation.EnforcePermission(android.Manifest.permission.INSTALL_CUSTOM_FONTS)
    @Override
    public @NonNull List<String> getCustomFontFamilyNames() {
        super.getCustomFontFamilyNames_enforcePermission();
        synchronized (mUpdatableFontDirLock) {
            return new ArrayList<>(getInstalledFontFamilyNames());
        }
    }

    /**
     * The font selection of {@code userId} without the font families that are not installed,
     * which count as not selected. The stored value stays, so the selection applies again once
     * they are installed again.
     */
    private @NonNull FontSelection readInstalledFontSelection(int userId) {
        return mStoredFontSelection.read(userId)
                .withoutFamilies(family -> !isFontFamilyInstalled(family));
    }

    @android.annotation.EnforcePermission(android.Manifest.permission.INSTALL_CUSTOM_FONTS)
    @Override
    public @NonNull List<String> installCustomFontFamilyFromFiles(
            @NonNull List<ParcelFileDescriptor> fds) {
        super.installCustomFontFamilyFromFiles_enforcePermission();
        Preconditions.checkCollectionNotEmptyWithName(fds, "fds");
        try (StagedFonts staged = mFontFileStaging.stage(fds)) {
            synchronized (mUpdatableFontDirLock) {
                final InstallResult result = mInstalledFonts.install(staged, getBaseFontConfig());
                if (result.getFamilyNames().isEmpty()) {
                    throw new ServiceSpecificException(toResultCode(result.getRefusals().get(0)),
                            "Every font file was refused");
                }
                updateSerializedFontMap();
                mUserFontOverlays.applyFontForStartedUsers();
                return result.getFamilyNames();
            }
        } catch (IOException e) {
            Slog.e(TAG, "Failed to stage font files", e);
            throw new ServiceSpecificException(
                    FontManager.RESULT_ERROR_FAILED_TO_WRITE_FONT_FILE, e.getMessage());
        } finally {
            for (ParcelFileDescriptor fd : fds) {
                try {
                    fd.close();
                } catch (IOException e) {
                    Slog.w(TAG, "Failed to close fd", e);
                }
            }
        }
    }

    private static @FontManager.ResultCode int toResultCode(@NonNull FontFileRefusal refusal) {
        return switch (refusal) {
            case COPY_FAILED, MOVE_FAILED -> FontManager.RESULT_ERROR_FAILED_TO_WRITE_FONT_FILE;
            case NOT_A_FONT, NO_TYPEFACE -> FontManager.RESULT_ERROR_INVALID_FONT_FILE;
            case FAMILY_NAME_MISSING, FAMILY_NAME_TAKEN ->
                    FontManager.RESULT_ERROR_INVALID_FONT_NAME;
        };
    }

    /** The custom font families, followed by the font families of the font packages. */
    @GuardedBy("mUpdatableFontDirLock")
    private @NonNull Set<String> getInstalledFontFamilyNames() {
        final Set<String> names = new LinkedHashSet<>(mInstalledFonts.getFamilyNames());
        names.addAll(mFontPackages.getFamilyNames());
        return names;
    }

    /** Whether the font map has {@code familyName}, from a font package or installed. */
    private boolean isFontFamilyInstalled(@NonNull String familyName) {
        synchronized (mUpdatableFontDirLock) {
            return mFontPackages.contains(familyName)
                    || (usesInstalledFonts() && mInstalledFonts.contains(familyName));
        }
    }

    /** The default font package of each use case whose package is present. */
    private @NonNull Map<FontUseCase.Kind, String> getDefaultFamilies() {
        final FontPackages fontPackages = mFontPackages;
        return mConfiguredDefaultFamilies.entrySet().stream()
                .filter(entry -> fontPackages.contains(entry.getValue()))
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    private static void closeFileDescriptors(@Nullable List<FontUpdateRequest> requests) {
        // Make sure we close every passed FD, even if 'requests' is constructed incorrectly and
        // some fields are null.
        if (requests == null) return;
        for (FontUpdateRequest request : requests) {
            if (request == null) continue;
            ParcelFileDescriptor fd = request.getFd();
            if (fd == null) continue;
            try {
                fd.close();
            } catch (IOException e) {
                Slog.w(TAG, "Failed to close fd", e);
            }
        }
    }

    /* package */ static class SystemFontException extends AndroidException {
        private final int mErrorCode;

        SystemFontException(@FontManager.ResultCode int errorCode, String msg, Throwable cause) {
            super(msg, cause);
            mErrorCode = errorCode;
        }

        SystemFontException(int errorCode, String msg) {
            super(msg);
            mErrorCode = errorCode;
        }

        @FontManager.ResultCode
        int getErrorCode() {
            return mErrorCode;
        }
    }

    /** Class to manage FontManagerService's lifecycle. */
    public static final class Lifecycle extends SystemService {
        private final FontManagerService mService;
        private final CompletableFuture<Void> mServiceStarted = new CompletableFuture<>();

        public Lifecycle(@NonNull Context context, boolean safeMode) {
            super(context);
            mService = new FontManagerService(context, safeMode, mServiceStarted);
        }

        @Override
        public void onStart() {
            LocalServices.addService(FontManagerInternal.class,
                    new FontManagerInternal() {
                        @Override
                        @Nullable
                        public SharedMemory getSerializedSystemFontMap() {
                            if (!Typeface.ENABLE_LAZY_TYPEFACE_INITIALIZATION) {
                                return null;
                            }
                            mServiceStarted.join();
                            return mService.getCurrentFontMap();
                        }
                    });
            publishBinderService(Context.FONT_SERVICE, mService);
            publishBinderService(IFontSelectionManager.DESCRIPTOR, mService.mFontSelectionService);
        }


        @Override
        public void onBootPhase(int phase) {
            final int latestFontLoadBootPhase =
                    (Flags.completeFontLoadInSystemServicesReady())
                            // Complete font load in the phase before PHASE_SYSTEM_SERVICES_READY
                            ? SystemService.PHASE_LOCK_SETTINGS_READY
                            : SystemService.PHASE_ACTIVITY_MANAGER_READY;
            if (phase == latestFontLoadBootPhase) {
                // Wait for FontManagerService to start since it will be needed after this point.
                mServiceStarted.join();
                mService.mUserFontOverlays.start();
                mService.moveEarlierReleaseFontChoices();
            }
        }

        @Override
        public void onUserStarting(@NonNull TargetUser user) {
            final int userId = user.getUserIdentifier();
            mServiceStarted.thenRun(() -> mService.mUserFontOverlays.applyFontForUser(userId));
        }
    }

    private static class FsverityUtilImpl implements UpdatableFontDir.FsverityUtil {

        private final String[] mDerCertPaths;

        FsverityUtilImpl(String[] derCertPaths) {
            mDerCertPaths = derCertPaths;
        }

        @Override
        public boolean isFromTrustedProvider(String fontPath, byte[] pkcs7Signature) {
            final byte[] digest = VerityUtils.getFsverityDigest(fontPath);
            if (digest == null) {
                Log.w(TAG, "Failed to get fs-verity digest for " + fontPath);
                return false;
            }
            for (String certPath : mDerCertPaths) {
                try (InputStream is = new FileInputStream(certPath)) {
                    if (VerityUtils.verifyPkcs7DetachedSignature(pkcs7Signature, digest, is)) {
                        return true;
                    }
                } catch (IOException e) {
                    Log.w(TAG, "Failed to read certificate file: " + certPath);
                }
            }
            return false;
        }

        @Override
        public void setUpFsverity(String filePath) throws IOException {
            VerityUtils.setUpFsverity(filePath);
        }

        @Override
        public boolean rename(File src, File dest) {
            // rename system call preserves fs-verity bit.
            return src.renameTo(dest);
        }
    }

    @NonNull
    private final Context mContext;

    private final boolean mIsSafeMode;

    /** Also guards the installed fonts. */
    private final Object mUpdatableFontDirLock = new Object();

    private String mDebugCertFilePath = null;

    @GuardedBy("mUpdatableFontDirLock")
    @Nullable
    private UpdatableFontDir mUpdatableFontDir;

    @GuardedBy("mUpdatableFontDirLock")
    @NonNull
    private final InstalledFontStore mInstalledFonts = new InstalledFontStore(
            new File(INSTALLED_FONTS_DIR), OtfFontFileParser::readFontFile,
            new OtfFontFileParser()::tryToCreateTypeface);

    /** Reads the font files to install without the lock, so a slow sender blocks no one else. */
    @NonNull
    private final FontFileStaging mFontFileStaging = mInstalledFonts.getStaging();

    // mSerializedFontMapLock can be acquired while holding mUpdatableFontDirLock.
    // mUpdatableFontDirLock should not be newly acquired while holding mSerializedFontMapLock.
    private final Object mSerializedFontMapLock = new Object();

    @GuardedBy("mSerializedFontMapLock")
    @Nullable
    private SharedMemory mSerializedFontMap = null;

    /** The font to whose x-height the fonts of font packages and installed fonts are scaled. */
    @NonNull
    private final FontSizeReference mFontSizeReference;

    @NonNull
    private final UserFontOverlays mUserFontOverlays;

    @NonNull
    private final FontSelectionService mFontSelectionService;

    private FontManagerService(
            Context context, boolean safeMode, CompletableFuture<Void> serviceStarted) {
        if (safeMode) {
            Slog.i(TAG, "Entering safe mode. Deleting all font updates.");
            UpdatableFontDir.deleteAllFiles(new File(FONT_FILES_DIR), new File(CONFIG_XML_FILE));
        }
        mContext = context;
        mIsSafeMode = safeMode;
        mConfiguredDefaultFamilies =
                FontUseCaseResources.readConfiguredDefaultFamilies(context.getResources());
        mStoredFontSelection = new StoredFontSelection(context.getContentResolver());
        mFontSizeReference = new FontSizeReference(context.getResources().getString(
                R.string.config_fontSizeAdjustReferenceFamily),
                OtfFontFileParser::readOpticalMetrics);
        mUserFontOverlays = new UserFontOverlays(context.getContentResolver(),
                context.getResources(), mStoredFontSelection, BackgroundThread.getHandler(),
                LocalServices.getService(OverlayManagerInternal.class),
                LocalServices.getService(ActivityManagerInternal.class),
                LocalServices.getService(UserManagerInternal.class),
                this::readInstalledFontSelection, this::getDefaultFamilies);
        mFontSelectionService = new FontSelectionService(context, mStoredFontSelection,
                this::readInstalledFontSelection, this::isFontFamilyInstalled,
                this::getDefaultFamilies);

        if (Flags.useOptimizedBoottimeFontLoading()) {
            Slog.i(TAG, "Using optimized boot-time font loading.");
            SystemServerInitThreadPool.submit(() -> {
                initialize();

                // Set system font map only if it is not the preinstalled one. Otherwise
                // `initialize` will have already loaded the system font map, so there's no need
                // to set the system font map again here.
                synchronized (mUpdatableFontDirLock) {
                    if (!usesPreinstalledFontMap()) {
                        setSystemFontMap();
                    }
                }
                serviceStarted.complete(null);
            }, "FontManagerService_create");
        } else {
            Slog.i(TAG, "Not using optimized boot-time font loading.");
            initialize();
            setSystemFontMap();
            serviceStarted.complete(null);
        }
    }

    private void setSystemFontMap() {
        try {
            Typeface.setSystemFontMap(getCurrentFontMap());
        } catch (IOException | ErrnoException e) {
            Slog.w(TAG, "Failed to set system font map of system_server");
        }
    }

    @Nullable
    private UpdatableFontDir createUpdatableFontDir() {
        // Never read updatable font files in safe mode.
        if (mIsSafeMode) return null;
        // If apk verity is supported, fs-verity should be available.
        if (!VerityUtils.isFsVeritySupported()) return null;

        String[] certs = mContext.getResources().getStringArray(
                R.array.config_fontManagerServiceCerts);

        if (mDebugCertFilePath != null && Build.IS_DEBUGGABLE) {
            String[] tmp = new String[certs.length + 1];
            System.arraycopy(certs, 0, tmp, 0, certs.length);
            tmp[certs.length] = mDebugCertFilePath;
            certs = tmp;
        }

        return new UpdatableFontDir(new File(FONT_FILES_DIR), new OtfFontFileParser(),
                new FsverityUtilImpl(certs), new File(CONFIG_XML_FILE));
    }

    /**
     * Add debug certificate to the cert list. This must be called only on debuggable build.
     *
     * @param debugCertPath a debug certificate file path
     */
    public void addDebugCertificate(@Nullable String debugCertPath) {
        mDebugCertFilePath = debugCertPath;
    }

    private void initialize() {
        // Font packages do not depend on fs-verity. FontPackages.load runs before the lock is
        // taken, since it calls PackageManager, reads APK files and writes font files to /data.
        final FontPackages fontPackages = FontPackages.load(mContext.getPackageManager());
        synchronized (mUpdatableFontDirLock) {
            mFontPackages = fontPackages;
            mInstalledFonts.load();
            // Read before UpdatableFontDir.loadFontFileMap, which deletes the file when it finds a
            // font directory it cannot load.
            mEarlierReleaseFontChoices =
                    EarlierReleaseFontChoices.read(new File(CONFIG_XML_FILE));
            mUpdatableFontDir = createUpdatableFontDir();
            if (usesPreinstalledFontMap()) {
                if (Flags.useOptimizedBoottimeFontLoading()) {
                    // Without fs-verity, font packages and installed fonts, load preinstalled
                    // system font map and use it for all apps.
                    Typeface.loadPreinstalledSystemFontMap();
                }
                setSerializedFontMap(serializeSystemServerFontMap());
            } else {
                if (mUpdatableFontDir != null) {
                    mUpdatableFontDir.loadFontFileMap();
                }
                updateSerializedFontMap();
            }
        }
        mConfiguredDefaultFamilies.forEach((kind, family) -> {
            if (!mFontPackages.contains(family)) {
                Slog.e(TAG, "Leaving out the default font of " + kind
                        + ", as its font package is missing: " + family);
            }
        });
    }

    /**
     * Moves the font choices of the release before the font selection into it, and then deletes
     * them from the font config file, so that they move once.
     */
    private void moveEarlierReleaseFontChoices() {
        final EarlierReleaseFontChoices choices = mEarlierReleaseFontChoices;
        if (choices.isEmpty()) {
            return;
        }
        mUserFontOverlays.moveEarlierReleaseChoices(choices, this::isFontFamilyInstalled,
                family -> mFontPackages.getReplacement(family),
                this::deleteEarlierReleaseFontChoices);
    }

    /** Writes the font config file again in the format of this release, without the choices. */
    private void deleteEarlierReleaseFontChoices() {
        synchronized (mUpdatableFontDirLock) {
            final AtomicFile configFile = new AtomicFile(new File(CONFIG_XML_FILE));
            final PersistentSystemFontConfig.Config config =
                    new PersistentSystemFontConfig.Config();
            try (FileInputStream in = configFile.openRead()) {
                PersistentSystemFontConfig.loadFromXml(in, config);
            } catch (FileNotFoundException e) {
                return;
            } catch (IOException | XmlPullParserException e) {
                Slog.e(TAG, "Keeping the font choices of the earlier release, as "
                        + CONFIG_XML_FILE + " cannot be read", e);
                return;
            }
            FileOutputStream out = null;
            try {
                out = configFile.startWrite();
                PersistentSystemFontConfig.writeToXml(out, config);
                configFile.finishWrite(out);
            } catch (IOException e) {
                configFile.failWrite(out);
                Slog.e(TAG, "Keeping the font choices of the earlier release, as "
                        + CONFIG_XML_FILE + " cannot be written", e);
            }
        }
    }

    /**
     * Whether the font map is the preinstalled system font map, as there are neither updatable
     * fonts, font packages nor installed fonts.
     */
    @GuardedBy("mUpdatableFontDirLock")
    private boolean usesPreinstalledFontMap() {
        return mUpdatableFontDir == null && mFontPackages.isEmpty() && !usesInstalledFonts();
    }

    /** Whether installed fonts go into the font map, which they never do in safe mode. */
    @GuardedBy("mUpdatableFontDirLock")
    private boolean usesInstalledFonts() {
        return !mIsSafeMode && !mInstalledFonts.isEmpty();
    }

    @android.annotation.EnforcePermission(android.Manifest.permission.INSTALL_CUSTOM_FONTS)
    @Override
    public @NonNull Map<String, String> getCustomFontFamilyDisplayNames() {
        super.getCustomFontFamilyDisplayNames_enforcePermission();
        return mFontPackages.getDisplayNames(mContext.getPackageManager());
    }

    @NonNull
    public Context getContext() {
        return mContext;
    }

    @Nullable /* package */ SharedMemory getCurrentFontMap() {
        synchronized (mSerializedFontMapLock) {
            return mSerializedFontMap;
        }
    }

    /* package */ void update(int baseVersion, List<FontUpdateRequest> requests)
            throws SystemFontException {
        synchronized (mUpdatableFontDirLock) {
            if (mUpdatableFontDir == null) {
                throw new SystemFontException(
                        FontManager.RESULT_ERROR_FONT_UPDATER_DISABLED,
                        "The font updater is disabled.");
            }
            // baseVersion == -1 only happens from shell command. This is filtered and treated as
            // error from SystemApi call.
            if (baseVersion != -1 && mUpdatableFontDir.getConfigVersion() != baseVersion) {
                throw new SystemFontException(
                        FontManager.RESULT_ERROR_VERSION_MISMATCH,
                        "The base config version is older than current.");
            }
            mUpdatableFontDir.update(requests);
            updateSerializedFontMap();
        }
    }

    /* package */ void updateFallbacks(List<FontUpdateRequest> fallbackRequests)
            throws SystemFontException {
        synchronized (mUpdatableFontDirLock) {
            if (mUpdatableFontDir == null) {
                throw new SystemFontException(
                        FontManager.RESULT_ERROR_FONT_UPDATER_DISABLED,
                        "The font updater is disabled.");
            }
            mUpdatableFontDir.updateFontFallbacks(fallbackRequests);
            updateSerializedFontMap();
        }
    }

    /**
     * Clears all updates and restarts FontManagerService.
     *
     * <p>CAUTION: this method is not safe. Existing processes may crash due to missing font files.
     * This method is only for {@link FontManagerShellCommand}.
     */
    /* package */ void clearUpdates() {
        UpdatableFontDir.deleteAllFiles(new File(FONT_FILES_DIR), new File(CONFIG_XML_FILE));
        initialize();
        mUserFontOverlays.applyFontForStartedUsers();
    }

    /**
     * Restarts FontManagerService, removing not-the-latest font files.
     *
     * <p>CAUTION: this method is not safe. Existing processes may crash due to missing font files.
     * This method is only for {@link FontManagerShellCommand}.
     */
    /* package */ void restart() {
        initialize();
        mUserFontOverlays.applyFontForStartedUsers();
    }

    /* package */ Map<String, File> getFontFileMap() {
        synchronized (mUpdatableFontDirLock) {
            if (mUpdatableFontDir == null) {
                return Collections.emptyMap();
            }
            return mUpdatableFontDir.getPostScriptMap();
        }
    }

    @Override
    public void dump(@NonNull FileDescriptor fd, @NonNull PrintWriter writer,
            @Nullable String[] args) {
        if (!DumpUtils.checkDumpPermission(mContext, TAG, writer)) return;
        new FontManagerShellCommand(this).dumpAll(new IndentingPrintWriter(writer, "  "));
    }

    @Override
    public void onShellCommand(@Nullable FileDescriptor in,
            @Nullable FileDescriptor out,
            @Nullable FileDescriptor err,
            @NonNull String[] args,
            @Nullable ShellCallback callback,
            @NonNull ResultReceiver result) {
        new FontManagerShellCommand(this).exec(this, in, out, err, args, callback, result);
    }

    /**
     * Returns an active system font configuration.
     */
    public @NonNull FontConfig getSystemFontConfig() {
        synchronized (mUpdatableFontDirLock) {
            final FontConfig config = getBaseFontConfig();
            return usesInstalledFonts()
                    ? mInstalledFonts.addFamiliesTo(config, mFontSizeReference) : config;
        }
    }

    /** The fonts of the font updater, or the preinstalled fonts, and those of the font packages. */
    @GuardedBy("mUpdatableFontDirLock")
    private @NonNull FontConfig getBaseFontConfig() {
        final FontConfig config = mUpdatableFontDir == null
                ? SystemFonts.getSystemPreinstalledFontConfig()
                : mUpdatableFontDir.getSystemFontConfig();
        return mFontPackages.addFamiliesTo(config, mFontSizeReference);
    }

    /** The preinstalled fonts and the fonts of the font packages, all from the system image. */
    private @NonNull FontConfig getSystemImageFontConfig() {
        return mFontPackages.addFamiliesTo(SystemFonts.getSystemPreinstalledFontConfig(),
                mFontSizeReference);
    }

    /**
     * Makes new serialized font map data and updates mSerializedFontMap.
     */
    private void updateSerializedFontMap() {
        SharedMemory serializedFontMap = serializeFontMap(getSystemFontConfig());
        if (serializedFontMap == null) {
            // Fallback to the fonts on the system image.
            serializedFontMap = serializeFontMap(getSystemImageFontConfig());
        }
        setSerializedFontMap(serializedFontMap);
    }

    @Nullable
    private static SharedMemory serializeFontMap(FontConfig fontConfig) {
        final ArrayMap<String, ByteBuffer> bufferCache = new ArrayMap<>();
        try {
            final Map<String, FontFamily[]> fallback =
                    SystemFonts.buildSystemFallback(fontConfig, bufferCache);
            final Map<String, Typeface> typefaceMap =
                    SystemFonts.buildSystemTypefaces(fontConfig, fallback);
            return Typeface.serializeFontMap(typefaceMap);
        } catch (IOException | ErrnoException e) {
            Slog.w(TAG, "Failed to serialize updatable font map. "
                    + "Retrying with system image fonts.", e);
            return null;
        } finally {
            // Unmap buffers promptly, as we map a lot of files and may hit mmap limit before
            // GC collects ByteBuffers and unmaps them.
            for (ByteBuffer buffer : bufferCache.values()) {
                if (buffer instanceof DirectByteBuffer) {
                    NioUtils.freeDirectBuffer(buffer);
                }
            }
        }
    }

    @Nullable
    private static SharedMemory serializeSystemServerFontMap() {
        try {
            return Typeface.serializeFontMap(Typeface.getSystemFontMap());
        } catch (IOException | ErrnoException e) {
            Slog.e(TAG, "Failed to serialize SystemServer system font map", e);
            return null;
        }
    }

    private void setSerializedFontMap(SharedMemory serializedFontMap) {
        SharedMemory oldFontMap = null;
        synchronized (mSerializedFontMapLock) {
            oldFontMap = mSerializedFontMap;
            mSerializedFontMap = serializedFontMap;
        }
        if (oldFontMap != null) {
            oldFontMap.close();
        }
    }
}
