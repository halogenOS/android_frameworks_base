// SPDX-FileCopyrightText: The halogenOS Project
// SPDX-License-Identifier: Apache-2.0

package com.android.systemui.keyguard.domain.interactor

import android.content.pm.UserInfo
import android.provider.Settings.Secure.LOCK_SCREEN_INDICATION_ABOVE_UDFPS
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import com.android.systemui.SysuiTestCase
import com.android.systemui.biometrics.data.repository.fakeFingerprintPropertyRepository
import com.android.systemui.kosmos.collectLastValue
import com.android.systemui.kosmos.runCurrent
import com.android.systemui.kosmos.runTest
import com.android.systemui.testKosmos
import com.android.systemui.user.data.repository.fakeUserRepository
import com.android.systemui.util.settings.fakeSettings
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith

@SmallTest
@RunWith(AndroidJUnit4::class)
class KeyguardIndicationPositionInteractorTest : SysuiTestCase() {
    private val kosmos = testKosmos()
    private val underTest by lazy { kosmos.keyguardIndicationPositionInteractor }

    @Test
    fun aboveChosen_udfps_isAbove() =
        kosmos.runTest {
            val isAboveUdfps by collectLastValue(underTest.isAboveUdfps)
            fakeFingerprintPropertyRepository.supportsUdfps()
            fakeSettings.putBoolForUser(LOCK_SCREEN_INDICATION_ABOVE_UDFPS, true, PRIMARY_USER.id)
            runCurrent()

            assertThat(isAboveUdfps).isTrue()
        }

    @Test
    fun nothingChosen_udfps_isBelow() =
        kosmos.runTest {
            val isAboveUdfps by collectLastValue(underTest.isAboveUdfps)
            fakeFingerprintPropertyRepository.supportsUdfps()
            runCurrent()

            assertThat(isAboveUdfps).isFalse()
        }

    @Test
    fun aboveChosen_sideFps_isBelow() =
        kosmos.runTest {
            val isAboveUdfps by collectLastValue(underTest.isAboveUdfps)
            fakeFingerprintPropertyRepository.supportsSideFps()
            fakeSettings.putBoolForUser(LOCK_SCREEN_INDICATION_ABOVE_UDFPS, true, PRIMARY_USER.id)
            runCurrent()

            assertThat(isAboveUdfps).isFalse()
        }

    @Test
    fun choiceChangedWhileObserved_followsChoice() =
        kosmos.runTest {
            val isAboveUdfps by collectLastValue(underTest.isAboveUdfps)
            fakeFingerprintPropertyRepository.supportsUdfps()
            runCurrent()
            assertThat(isAboveUdfps).isFalse()

            fakeSettings.putBoolForUser(LOCK_SCREEN_INDICATION_ABOVE_UDFPS, true, PRIMARY_USER.id)
            runCurrent()
            assertThat(isAboveUdfps).isTrue()

            fakeSettings.putBoolForUser(LOCK_SCREEN_INDICATION_ABOVE_UDFPS, false, PRIMARY_USER.id)
            runCurrent()
            assertThat(isAboveUdfps).isFalse()
        }

    @Test
    fun userSwitched_followsChoiceOfSelectedUser() =
        kosmos.runTest {
            val isAboveUdfps by collectLastValue(underTest.isAboveUdfps)
            fakeFingerprintPropertyRepository.supportsUdfps()
            fakeUserRepository.setUserInfos(listOf(PRIMARY_USER, SECONDARY_USER))
            fakeUserRepository.setSelectedUserInfo(PRIMARY_USER)
            fakeSettings.putBoolForUser(LOCK_SCREEN_INDICATION_ABOVE_UDFPS, true, PRIMARY_USER.id)
            runCurrent()
            assertThat(isAboveUdfps).isTrue()

            fakeUserRepository.setSelectedUserInfo(SECONDARY_USER)
            runCurrent()
            assertThat(isAboveUdfps).isFalse()
        }

    private companion object {
        val PRIMARY_USER = UserInfo(0, "primary", 0)
        val SECONDARY_USER = UserInfo(10, "secondary", 0)
    }
}
