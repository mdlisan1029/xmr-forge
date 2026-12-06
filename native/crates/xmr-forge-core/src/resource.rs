//! Platform-neutral resource and thermal safety policy.
//!
//! This module evaluates real telemetry supplied by a platform adapter. It
//! does not read sensors or enforce CPU quotas itself. Android, Windows, and
//! Linux adapters must connect this policy to their native telemetry APIs and
//! apply ReduceLoad/Stop decisions before a miner can be considered production
//! ready.

use crate::config::ResourceLimits;

/// Thermal state reported by the operating system or a hardware sensor adapter.
/// Unknown is deliberately fail-closed: mining must not continue without a
/// functioning thermal-protection signal.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum ThermalStatus {
    Normal,
    Serious,
    Critical,
    Shutdown,
    Unknown,
}

/// A point-in-time sample. CPU usage is expected as system-wide percent (0-100),
/// not process-relative percent. No values are fabricated when a sensor is absent.
#[derive(Debug, Clone, Copy, PartialEq)]
pub struct ResourceSample {
    pub cpu_percent: Option<f32>,
    pub thermal_status: ThermalStatus,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum ResourceDecision {
    Continue,
    /// The adapter should reduce miner load and sample again promptly.
    ReduceLoad(CpuLimitExceededOrTelemetryMissing),
    /// The adapter must stop the miner and report the reason to the UI.
    Stop(ResourceStopReason),
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum CpuLimitExceededOrTelemetryMissing {
    CpuLimitExceeded,
    CpuTelemetryUnavailable,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum ResourceStopReason {
    ThermalCritical,
    ThermalShutdown,
    ThermalTelemetryUnavailable,
    InvalidCpuTelemetry,
    InvalidCpuLimit,
}

#[derive(Debug, Default, Clone, Copy)]
pub struct ResourceGuard;

impl ResourceGuard {
    /// Evaluate one sample against the user's validated resource policy.
    ///
    /// A CPU reading above the configured limit requests load reduction.
    /// Serious thermal state also requests load reduction; critical/shutdown
    /// states require stopping. Missing thermal telemetry fails closed.
    pub fn evaluate(
        limits: &ResourceLimits,
        sample: ResourceSample,
    ) -> ResourceDecision {
        if !(10..=100).contains(&limits.max_cpu_percent) {
            return ResourceDecision::Stop(ResourceStopReason::InvalidCpuLimit);
        }

        match sample.thermal_status {
            ThermalStatus::Critical => {
                return ResourceDecision::Stop(ResourceStopReason::ThermalCritical);
            }
            ThermalStatus::Shutdown => {
                return ResourceDecision::Stop(ResourceStopReason::ThermalShutdown);
            }
            ThermalStatus::Unknown => {
                return ResourceDecision::Stop(ResourceStopReason::ThermalTelemetryUnavailable);
            }
            ThermalStatus::Serious => {
                return ResourceDecision::ReduceLoad(
                    CpuLimitExceededOrTelemetryMissing::CpuLimitExceeded,
                );
            }
            ThermalStatus::Normal => {}
        }

        let Some(cpu) = sample.cpu_percent else {
            return ResourceDecision::ReduceLoad(
                CpuLimitExceededOrTelemetryMissing::CpuTelemetryUnavailable,
            );
        };

        if !cpu.is_finite() || !(0.0..=100.0).contains(&cpu) {
            return ResourceDecision::Stop(ResourceStopReason::InvalidCpuTelemetry);
        }

        if cpu > f32::from(limits.max_cpu_percent) {
            return ResourceDecision::ReduceLoad(
                CpuLimitExceededOrTelemetryMissing::CpuLimitExceeded,
            );
        }

        ResourceDecision::Continue
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn limits() -> ResourceLimits {
        ResourceLimits {
            max_threads: 2,
            max_cpu_percent: 50,
            thermal_protection: true,
        }
    }

    fn sample(cpu: Option<f32>, thermal_status: ThermalStatus) -> ResourceSample {
        ResourceSample { cpu_percent: cpu, thermal_status }
    }

    #[test]
    fn continues_when_cpu_and_thermal_state_are_within_policy() {
        assert_eq!(
            ResourceGuard::evaluate(&limits(), sample(Some(42.0), ThermalStatus::Normal)),
            ResourceDecision::Continue
        );
    }

    #[test]
    fn requests_load_reduction_above_cpu_limit() {
        assert_eq!(
            ResourceGuard::evaluate(&limits(), sample(Some(51.0), ThermalStatus::Normal)),
            ResourceDecision::ReduceLoad(CpuLimitExceededOrTelemetryMissing::CpuLimitExceeded)
        );
    }

    #[test]
    fn requests_load_reduction_when_cpu_telemetry_is_missing() {
        assert_eq!(
            ResourceGuard::evaluate(&limits(), sample(None, ThermalStatus::Normal)),
            ResourceDecision::ReduceLoad(CpuLimitExceededOrTelemetryMissing::CpuTelemetryUnavailable)
        );
    }

    #[test]
    fn serious_thermal_state_requests_load_reduction() {
        assert_eq!(
            ResourceGuard::evaluate(&limits(), sample(Some(20.0), ThermalStatus::Serious)),
            ResourceDecision::ReduceLoad(CpuLimitExceededOrTelemetryMissing::CpuLimitExceeded)
        );
    }

    #[test]
    fn critical_thermal_state_requires_stop() {
        assert_eq!(
            ResourceGuard::evaluate(&limits(), sample(Some(20.0), ThermalStatus::Critical)),
            ResourceDecision::Stop(ResourceStopReason::ThermalCritical)
        );
    }

    #[test]
    fn shutdown_thermal_state_requires_stop() {
        assert_eq!(
            ResourceGuard::evaluate(&limits(), sample(Some(20.0), ThermalStatus::Shutdown)),
            ResourceDecision::Stop(ResourceStopReason::ThermalShutdown)
        );
    }

    #[test]
    fn missing_thermal_signal_fails_closed() {
        assert_eq!(
            ResourceGuard::evaluate(&limits(), sample(Some(20.0), ThermalStatus::Unknown)),
            ResourceDecision::Stop(ResourceStopReason::ThermalTelemetryUnavailable)
        );
    }

    #[test]
    fn invalid_cpu_readings_require_stop() {
        assert_eq!(
            ResourceGuard::evaluate(&limits(), sample(Some(f32::NAN), ThermalStatus::Normal)),
            ResourceDecision::Stop(ResourceStopReason::InvalidCpuTelemetry)
        );
        assert_eq!(
            ResourceGuard::evaluate(&limits(), sample(Some(101.0), ThermalStatus::Normal)),
            ResourceDecision::Stop(ResourceStopReason::InvalidCpuTelemetry)
        );
    }

    #[test]
    fn invalid_cpu_limit_requires_stop() {
        let mut policy = limits();
        policy.max_cpu_percent = 0;
        assert_eq!(
            ResourceGuard::evaluate(&policy, sample(Some(20.0), ThermalStatus::Normal)),
            ResourceDecision::Stop(ResourceStopReason::InvalidCpuLimit)
        );
    }
}
