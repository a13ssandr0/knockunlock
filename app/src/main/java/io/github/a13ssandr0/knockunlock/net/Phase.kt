// Copyright (C) 2026 Alessandro Campolo
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.a13ssandr0.knockunlock.net

/** Phases of an opening, reported in real time (widgets show them while the connection progresses). */
sealed interface Phase {
    /** Connection attempt [attempt] of [of] (retries if the controller does not answer). */
    data class Connecting(val attempt: Int, val of: Int) : Phase

    /** Connected: signing in. */
    data object Authenticating : Phase

    /** Open command accepted by the controller. */
    data object Unlocked : Phase

    data class Failed(val kind: Kind, val message: String) : Phase

    enum class Kind {
        /** No answer after all attempts (or no route to the controller). */
        UNREACHABLE,

        /** The controller answered and rejected username/password. */
        CREDENTIALS,

        OTHER,
    }
}
