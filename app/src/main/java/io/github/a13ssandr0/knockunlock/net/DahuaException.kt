// Copyright (C) 2026 Alessandro Campolo
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.a13ssandr0.knockunlock.net

import java.io.IOException

/**
 * Controller error with a [kind] that code can read: the UI decides what to do from the type (e.g. suggest
 * checking the credentials), never by comparing text, which depends on the language.
 */
class DahuaException(val kind: Phase.Kind, message: String) : IOException(message)
