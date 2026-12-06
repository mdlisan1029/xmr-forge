//! JNI boundary for Android resource telemetry.
//!
//! This library only evaluates telemetry through xmr-forge-core. It does not
//! start, stop, or throttle a mining process. The Android adapter must treat
//! every unknown/native-error result as STOP.

use jni::objects::JClass;
use jni::sys::{jboolean, jfloat, jint};
use jni::JNIEnv;
use std::panic::{catch_unwind, AssertUnwindSafe};
use xmr_forge_core::{
    ResourceDecision, ResourceGuard, ResourceLimits, ResourceReductionReason,
    ResourceSample, ResourceStopReason, ThermalStatus,
};

pub const DECISION_CONTINUE: jint = 0;
pub const DECISION_REDUCE_CPU_LIMIT: jint = 1;
pub const DECISION_REDUCE_CPU_UNAVAILABLE: jint = 2;
pub const DECISION_REDUCE_THERMAL_SERIOUS: jint = 3;
pub const DECISION_STOP_THERMAL_CRITICAL: jint = 10;
pub const DECISION_STOP_THERMAL_SHUTDOWN: jint = 11;
pub const DECISION_STOP_THERMAL_UNKNOWN: jint = 12;
pub const DECISION_STOP_INVALID_CPU: jint = 13;
pub const DECISION_STOP_INVALID_LIMIT: jint = 14;
pub const DECISION_STOP_BRIDGE_ERROR: jint = 15;

/// Stable integer contract shared with NativeResourceGuard.kt.
pub fn evaluate_policy(
    cpu_percent: f32,
    has_cpu: bool,
    thermal_code: i32,
    max_cpu_percent: i32,
) -> jint {
    let thermal_status = match thermal_code {
        0 => ThermalStatus::Normal,
        1 => ThermalStatus::Serious,
        2 => ThermalStatus::Critical,
        3 => ThermalStatus::Shutdown,
        _ => ThermalStatus::Unknown,
    };

    let Ok(max_cpu_percent) = u8::try_from(max_cpu_percent) else {
        return DECISION_STOP_INVALID_LIMIT;
    };

    let limits = ResourceLimits {
        max_threads: 1,
        max_cpu_percent,
        thermal_protection: true,
    };
    let sample = ResourceSample {
        cpu_percent: if has_cpu { Some(cpu_percent) } else { None },
        thermal_status,
    };

    match ResourceGuard::evaluate(&limits, sample) {
        ResourceDecision::Continue => DECISION_CONTINUE,
        ResourceDecision::ReduceLoad(ResourceReductionReason::CpuLimitExceeded) => {
            DECISION_REDUCE_CPU_LIMIT
        }
        ResourceDecision::ReduceLoad(ResourceReductionReason::CpuTelemetryUnavailable) => {
            DECISION_REDUCE_CPU_UNAVAILABLE
        }
        ResourceDecision::ReduceLoad(ResourceReductionReason::ThermalSerious) => {
            DECISION_REDUCE_THERMAL_SERIOUS
        }
        ResourceDecision::Stop(ResourceStopReason::ThermalCritical) => {
            DECISION_STOP_THERMAL_CRITICAL
        }
        ResourceDecision::Stop(ResourceStopReason::ThermalShutdown) => {
            DECISION_STOP_THERMAL_SHUTDOWN
        }
        ResourceDecision::Stop(ResourceStopReason::ThermalTelemetryUnavailable) => {
            DECISION_STOP_THERMAL_UNKNOWN
        }
        ResourceDecision::Stop(ResourceStopReason::InvalidCpuTelemetry) => {
            DECISION_STOP_INVALID_CPU
        }
        ResourceDecision::Stop(ResourceStopReason::InvalidCpuLimit) => {
            DECISION_STOP_INVALID_LIMIT
        }
    }
}

#[no_mangle]
pub extern "system" fn Java_com_xmrforge_platform_NativeResourceGuard_nativeEvaluate(
    _env: JNIEnv<'_>,
    _class: JClass<'_>,
    cpu_percent: jfloat,
    has_cpu: jboolean,
    thermal_code: jint,
    max_cpu_percent: jint,
) -> jint {
    catch_unwind(AssertUnwindSafe(|| {
        evaluate_policy(cpu_percent, has_cpu != 0, thermal_code, max_cpu_percent)
    }))
    .unwrap_or(DECISION_STOP_BRIDGE_ERROR)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn normal_sample_continues() {
        assert_eq!(evaluate_policy(35.0, true, 0, 70), DECISION_CONTINUE);
    }

    #[test]
    fn serious_thermal_requests_reduction() {
        assert_eq!(
            evaluate_policy(35.0, true, 1, 70),
            DECISION_REDUCE_THERMAL_SERIOUS
        );
    }

    #[test]
    fn unknown_thermal_fails_closed() {
        assert_eq!(
            evaluate_policy(20.0, true, 99, 70),
            DECISION_STOP_THERMAL_UNKNOWN
        );
    }

    #[test]
    fn missing_cpu_requests_reduction() {
        assert_eq!(
            evaluate_policy(0.0, false, 0, 70),
            DECISION_REDUCE_CPU_UNAVAILABLE
        );
    }

    #[test]
    fn invalid_cpu_limit_stops() {
        assert_eq!(
            evaluate_policy(20.0, true, 0, 101),
            DECISION_STOP_INVALID_LIMIT
        );
    }
}
