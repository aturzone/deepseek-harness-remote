// Carries bridge frames from Blood to ir.aturzone.openhub.bridge.Bridge. It reads no field of a frame.
// Frames from Java to Blood travel through BloodView.postEvent.
#pragma once

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

// Header and largest payload; equal to bridge/Frame.java.
#define OPENHUB_FRAME_HEADER 16u
#define OPENHUB_FRAME_MAX (OPENHUB_FRAME_HEADER + 256u * 1024u)

// Call once from JNI_OnLoad, where FindClass uses the app's class loader.
bool openhub_bridge_init(uint64_t java_vm);

// Copy one frame to Java. Call on a thread the JVM knows, as BloodView's render thread is.
// False when the size is out of bounds, the thread is unknown, or Java threw.
bool openhub_bridge_send(const uint8_t *frame, size_t len);

// Wall-clock milliseconds since the Unix epoch, for openhub.port.clock.HostClock.
int64_t openhub_clock_wall_ms(void);
