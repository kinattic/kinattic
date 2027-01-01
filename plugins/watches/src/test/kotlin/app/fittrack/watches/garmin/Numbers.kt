// SPDX-License-Identifier: AGPL-3.0-or-later
package app.fittrack.watches.garmin

// Kinds of messages, events the phone reports, and services inside protocol buffers.
internal const val RESPONSE = 5000
internal const val DOWNLOAD_REQUEST = 5002
internal const val FILE_DATA = 5004
internal const val FILTER = 5007
internal const val FILE_AVAILABLE = 5009
internal const val FIT_DEFINITION = 5011
internal const val FIT_DATA = 5012
internal const val WEATHER_REQUEST = 5014
internal const val BATTERY_STATUS = 5023
internal const val DEVICE_INFORMATION = 5024
internal const val DEVICE_SETTINGS = 5026
internal const val SYSTEM_EVENT = 5030
internal const val NOTE_UPDATE = 5033
internal const val NOTE_CONTROL = 5034
internal const val NOTE_DATA = 5035
internal const val NOTIFICATIONS = 5036
internal const val SUPPORTED_FILE_TYPES = 5031
internal const val NOTIFICATION_SUBSCRIPTION = 5036
internal const val SYNCHRONIZATION = 5037
internal const val PROTOBUF_REQUEST = 5043
internal const val PROTOBUF_RESPONSE = 5044
internal const val CONFIGURATION = 5050
internal const val CURRENT_TIME = 5052
internal const val AUTH_NEGOTIATION = 5101
internal const val SYNC_COMPLETE = 0
internal const val PAIR_COMPLETE = 4
internal const val SYNC_READY = 8
internal const val SETUP_WIZARD_COMPLETE = 14
internal const val TIME_UPDATED = 16
internal const val DEVICE_STATUS = 8
internal const val FILE_SYNC = 43
internal const val CHUNK = 375

internal const val HEART_RATE = 6
internal const val STEPS = 7
