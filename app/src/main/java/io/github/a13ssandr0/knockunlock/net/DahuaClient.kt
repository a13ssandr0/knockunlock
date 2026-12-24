// Copyright (C) 2026 Alessandro Campolo
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.a13ssandr0.knockunlock.net

import io.github.a13ssandr0.knockunlock.AppStrings
import io.github.a13ssandr0.knockunlock.R
import io.github.a13ssandr0.knockunlock.data.Device
import io.github.a13ssandr0.knockunlock.data.Door
import io.github.a13ssandr0.knockunlock.data.DoorRef
import io.github.a13ssandr0.knockunlock.data.SessionLock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.ConnectException
import java.net.InetSocketAddress
import java.net.NoRouteToHostException
import java.net.Socket
import java.net.SocketTimeoutException
import java.security.MessageDigest

/**
 * Client for the Dahua DHIP protocol. Two-step login (realm+random challenge, then double MD5), then JSON
 * commands. Read-only functions (discoverDoors) never touch the relays; only openDoors sends
 * accessControl.openDoor and it must be called only from an explicit user action (button, tile, widget),
 * always after the biometric verification.
 *
 * Every user-facing message comes from strings.xml (through [AppStrings]); errors carry a [Phase.Kind] in
 * [DahuaException], so whoever shows them never has to compare text.
 */
object DahuaClient {
    /** TCP connection attempts before giving up (no command has been sent yet: retrying is safe). */
    const val CONNECT_ATTEMPTS = 3

    /** Reads from the controller how many doors it has (read-only). */
    suspend fun discoverDoors(device: Device): Result<List<Door>> = withContext(Dispatchers.IO) {
        if (device.isDemo) return@withContext Result.success((0 until DEMO_DOORS).map { Door(index = it) })
        connect(device) { s ->
            var count = -1
            val inst = s.call("accessControlManager.factory.instance")
            val oid = inst.optLong("result", -1)
            if (oid >= 0) {
                val caps = s.call("accessControlManager.getCaps", null, oid)
                count = caps.optJSONObject("params")?.optJSONObject("caps")
                    ?.optInt("AccessControlChannels", -1) ?: -1
                runCatching { s.call("accessControlManager.destroy", null, oid) }
            }
            if (count <= 0) { // fallback: valid channels answer getConfig
                var c = 0
                while (c < 32) {
                    val r = s.call("configManager.getConfig", JSONObject().put("name", "AccessControl").put("channel", c))
                    if (!r.optBoolean("result", false)) break
                    c++
                }
                count = c
            }
            if (count <= 0) throw DahuaException(Phase.Kind.OTHER, AppStrings.get(R.string.err_no_doors_reported))
            (0 until count).map { Door(index = it) }
        }
    }

    /**
     * OPENS the given doors. Call ONLY from an explicit user action, after biometrics.
     * Several doors of the same device share a single session.
     *
     * [onPhase] receives the progress of each door (connection and attempts, sign-in, unlocked, error) from the
     * network thread: widgets use it to show the state in real time.
     */
    suspend fun openDoors(
        refs: List<DoorRef>,
        onPhase: (DoorRef, Phase) -> Unit = { _, _ -> },
    ): Result<String> = withContext(Dispatchers.IO) {
        if (refs.isEmpty()) {
            return@withContext Result.failure(DahuaException(Phase.Kind.OTHER, AppStrings.get(R.string.err_no_doors_configured)))
        }
        var opened = 0
        val errors = mutableListOf<String>()
        // Credentials come ONLY from the unlocked session (SessionLock): take them all now, before any
        // network wait, so a lock halfway through does not leave them in use.
        val unlocked = refs.map { it.deviceId }.distinct().associateWith { SessionLock.device(it) }
        for ((deviceId, group) in refs.groupBy { it.deviceId }) {
            val done = mutableSetOf<DoorRef>()
            fun report(p: Phase, only: List<DoorRef> = group) = only.forEach { onPhase(it, p) }

            val device = unlocked.getValue(deviceId)
            if (device == null) {
                val msg = SessionLock.error(deviceId) ?: AppStrings.get(R.string.err_app_locked)
                errors += msg
                report(Phase.Failed(Phase.Kind.OTHER, msg))
                continue
            }
            if (device.isDemo) {
                for (ref in group) {
                    onPhase(ref, Phase.Connecting(1, CONNECT_ATTEMPTS))
                    delay(800)
                    opened++
                    onPhase(ref, Phase.Unlocked)
                }
                continue
            }
            val r = connect(device, { report(it) }) { s ->
                for (ref in group) {
                    // "channel" of factory.instance has no effect; DoorIndex selects the door.
                    val inst = s.call("accessControl.factory.instance", JSONObject().put("channel", ref.doorIndex))
                    val oid = inst.optLong("result", -1)
                    if (oid < 0) {
                        throw DahuaException(
                            Phase.Kind.OTHER, AppStrings.get(R.string.err_cannot_instantiate_door, ref.doorIndex + 1)
                        )
                    }
                    val res = s.call(
                        "accessControl.openDoor",
                        JSONObject().apply {
                            put("DoorIndex", ref.doorIndex)
                            put("ShortNumber", "9901#${ref.doorIndex}")
                            put("Type", "Remote")
                            put("OpenDoorType", "Remote")
                            put("UserID", "")
                        },
                        oid
                    )
                    runCatching { s.call("accessControl.destroy", null, oid) }
                    if (res.optBoolean("result", false)) {
                        opened++
                        done += ref
                        onPhase(ref, Phase.Unlocked)
                    } else {
                        errors += AppStrings.get(R.string.err_door_rejected, device.name, ref.doorIndex + 1)
                        onPhase(ref, Phase.Failed(Phase.Kind.OTHER, AppStrings.get(R.string.err_door_rejected_short)))
                    }
                }
            }
            r.exceptionOrNull()?.let { e ->
                val msg = e.message ?: AppStrings.get(R.string.error_generic)
                errors += AppStrings.get(R.string.err_device_prefixed, device.name, msg)
                val kind = (e as? DahuaException)?.kind ?: Phase.Kind.OTHER
                // Only the doors not opened yet: the ones already unlocked stay "unlocked".
                report(Phase.Failed(kind, msg), group.filterNot { it in done })
            }
        }
        val problems = errors.joinToString("; ")
        when {
            opened > 0 && errors.isEmpty() ->
                Result.success(
                    if (opened == 1) AppStrings.get(R.string.result_sent_one)
                    else AppStrings.get(R.string.result_sent_many, opened)
                )
            opened > 0 -> Result.success(AppStrings.plural(R.plurals.result_partial, opened, opened, problems))
            else -> Result.failure(
                DahuaException(
                    Phase.Kind.OTHER,
                    problems.ifEmpty { AppStrings.get(R.string.result_failed_default) }
                )
            )
        }
    }

    /**
     * Demo mode, to try the app without a controller (store reviewers included): a device whose address is
     * "demo" has four doors that "open" without any network traffic.
     */
    private val Device.isDemo get() = host.equals("demo", ignoreCase = true)
    private const val DEMO_DOORS = 4

    // ---- connection and login -------------------------------------------------------------

    /**
     * Opens the TCP connection with [CONNECT_ATTEMPTS] attempts, reporting each one. Retrying is safe: no command
     * has been sent yet (after a command is sent we NEVER retry, so as not to open twice).
     */
    private fun openSocket(device: Device, report: (Phase) -> Unit): Socket {
        val where = "${device.host}:${device.port}"
        var last: DahuaException? = null
        repeat(CONNECT_ATTEMPTS) { attempt ->
            report(Phase.Connecting(attempt + 1, CONNECT_ATTEMPTS))
            val s = Socket()
            try {
                s.connect(InetSocketAddress(device.host, device.port), 4000)
                s.soTimeout = 6000
                return s
            } catch (e: SocketTimeoutException) {
                last = DahuaException(Phase.Kind.UNREACHABLE, AppStrings.get(R.string.err_timeout_connect, where))
            } catch (e: NoRouteToHostException) {
                last = DahuaException(Phase.Kind.UNREACHABLE, AppStrings.get(R.string.err_no_route_vpn, device.host))
            } catch (e: ConnectException) {
                val refused = e.message.orEmpty().contains("refused", true)
                last = DahuaException(
                    Phase.Kind.UNREACHABLE,
                    if (refused) AppStrings.get(R.string.err_refused, where)
                    else AppStrings.get(R.string.err_net_unreachable, device.host)
                )
            } catch (e: IOException) {
                last = DahuaException(Phase.Kind.UNREACHABLE, AppStrings.get(R.string.err_network_to, where, e.message ?: ""))
            }
            runCatching { s.close() }
            if (attempt < CONNECT_ATTEMPTS - 1) Thread.sleep(500)
        }
        throw last!!
    }

    private fun <T> connect(
        device: Device,
        report: (Phase) -> Unit = {},
        block: (DhipSession) -> T,
    ): Result<T> = try {
        openSocket(device, report).use { socket ->
            val session = DhipSession(socket)
            report(Phase.Authenticating)
            login(session, device)
            Result.success(block(session))
        }
    } catch (e: DahuaException) {
        Result.failure(e)
    } catch (e: SocketTimeoutException) {
        // Connected but the controller stopped answering: typical of slow or unstable tunnels.
        Result.failure(DahuaException(Phase.Kind.OTHER, AppStrings.get(R.string.err_read_timeout, device.host)))
    } catch (e: IOException) {
        Result.failure(DahuaException(Phase.Kind.OTHER, e.message ?: AppStrings.get(R.string.err_network_generic)))
    } catch (e: Exception) {
        Result.failure(DahuaException(Phase.Kind.OTHER, AppStrings.get(R.string.err_unexpected_response)))
    }

    private fun login(s: DhipSession, d: Device) {
        val challenge = s.call(
            "global.login",
            JSONObject().put("userName", d.user).put("password", "")
                .put("clientType", "Console").put("loginType", "Direct")
        )
        val p = challenge.optJSONObject("params")
            ?: throw DahuaException(Phase.Kind.OTHER, AppStrings.get(R.string.err_unexpected_response))
        val encryption = p.optString("encryption", "Default")
        if (encryption != "Default") {
            throw DahuaException(Phase.Kind.OTHER, AppStrings.get(R.string.err_encryption_unsupported, encryption))
        }
        s.sessionId = challenge.optLong("session", 0)

        val h1 = md5("${d.user}:${p.getString("realm")}:${d.password}")
        val h2 = md5("${d.user}:${p.getString("random")}:$h1")
        val result = s.call(
            "global.login",
            JSONObject().put("userName", d.user).put("ipAddr", "127.0.0.1").put("loginType", "Direct")
                .put("clientType", "Console").put("authorityType", "Default")
                .put("passwordType", "Default").put("password", h2)
        )
        if (!result.optBoolean("result", false)) {
            throw DahuaException(Phase.Kind.CREDENTIALS, AppStrings.get(R.string.err_credentials_rejected))
        }
        s.sessionId = result.optLong("session", s.sessionId)
    }

    private fun md5(s: String): String =
        MessageDigest.getInstance("MD5").digest(s.toByteArray(Charsets.ISO_8859_1))
            .joinToString("") { "%02x".format(it) }.uppercase()
}
