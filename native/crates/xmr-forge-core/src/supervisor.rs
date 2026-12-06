//! Safe process-supervision boundary for native platform adapters.
//!
//! This module deliberately contains no OS process implementation and no miner
//! command-line builder. Platform backends must pass arguments as an argv list
//! (never through a shell), enforce resource limits, and implement termination.

use crate::config::MiningConfig;
use crate::engine::EngineError;
use crate::resource::ResourceDecision;

/// A release identity pinned by the application, not supplied by a remote UI.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct ArtifactPolicy {
    pub version: String,
    /// Lowercase hexadecimal SHA-256 digest.
    pub sha256: String,
}

impl ArtifactPolicy {
    pub fn validate(&self) -> Result<(), SupervisorError> {
        if self.version.trim().is_empty()
            || self.sha256.len() != 64
            || !self.sha256.bytes().all(|b| b.is_ascii_hexdigit())
        {
            return Err(SupervisorError::InvalidArtifactPolicy);
        }
        Ok(())
    }
}

/// Created only by an ArtifactVerifier after checking the pinned release.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct VerifiedArtifact {
    pub executable_path: String,
    pub version: String,
    pub sha256: String,
}

pub trait ArtifactVerifier {
    fn verify(&mut self, policy: &ArtifactPolicy) -> Result<VerifiedArtifact, SupervisorError>;
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct ProcessHandle(pub u64);

/// Platform implementation owns argv construction, OS resource controls,
/// process-group handling, and graceful-then-forced termination.
pub trait ProcessController {
    fn spawn(
        &mut self,
        artifact: &VerifiedArtifact,
        config: &MiningConfig,
    ) -> Result<ProcessHandle, SupervisorError>;
    fn is_running(&mut self, handle: ProcessHandle) -> Result<bool, SupervisorError>;
    fn terminate(&mut self, handle: ProcessHandle) -> Result<(), SupervisorError>;
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub enum SupervisorError {
    InvalidArtifactPolicy,
    InvalidConfiguration,
    ArtifactVerificationFailed,
    ArtifactIdentityMismatch,
    InvalidExecutablePath,
    UnsupportedMiningMode,
    ProcessAlreadyRunning,
    ProcessNotRunning,
    ProcessStartFailed,
    ProcessStatusFailed,
    ProcessStopFailed,
}

/// Result of applying a resource-safety decision to the supervised process.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum SafetyActionResult {
    NoProcess,
    Continued,
    /// Stopped because verified runtime load reduction is not implemented yet.
    Stopped,
}

impl From<SupervisorError> for EngineError {
    fn from(error: SupervisorError) -> Self {
        match error {
            SupervisorError::InvalidConfiguration => EngineError::InvalidConfiguration,
            SupervisorError::ProcessAlreadyRunning => EngineError::AlreadyRunning,
            SupervisorError::ProcessNotRunning => EngineError::NotRunning,
            SupervisorError::ProcessStartFailed => EngineError::StartupFailed,
            SupervisorError::ProcessStopFailed => EngineError::StopFailed,
            _ => EngineError::EngineNotInstalled,
        }
    }
}

/// Coordinates verification and process lifecycle without shell execution.
pub struct ProcessSupervisor<V, P> {
    verifier: V,
    process: P,
    policy: ArtifactPolicy,
    handle: Option<ProcessHandle>,
}

impl<V: ArtifactVerifier, P: ProcessController> ProcessSupervisor<V, P> {
    pub fn new(verifier: V, process: P, policy: ArtifactPolicy) -> Result<Self, SupervisorError> {
        policy.validate()?;
        Ok(Self { verifier, process, policy, handle: None })
    }

    pub fn is_active(&mut self) -> Result<bool, SupervisorError> {
        let Some(handle) = self.handle else { return Ok(false) };
        match self.process.is_running(handle) {
            Ok(true) => Ok(true),
            Ok(false) => {
                self.handle = None;
                Ok(false)
            }
            Err(_) => Err(SupervisorError::ProcessStatusFailed),
        }
    }

    pub fn start(
        &mut self,
        config: &MiningConfig,
        logical_cores: u16,
    ) -> Result<(), SupervisorError> {
        config.validate(logical_cores).map_err(|_| SupervisorError::InvalidConfiguration)?;
        if self.is_active()? {
            return Err(SupervisorError::ProcessAlreadyRunning);
        }

        let artifact = self.verifier.verify(&self.policy)
            .map_err(|_| SupervisorError::ArtifactVerificationFailed)?;
        if artifact.version != self.policy.version
            || !artifact.sha256.eq_ignore_ascii_case(&self.policy.sha256)
        {
            return Err(SupervisorError::ArtifactIdentityMismatch);
        }
        if artifact.executable_path.trim().is_empty() {
            return Err(SupervisorError::InvalidExecutablePath);
        }

        // The platform backend must execute the verified path directly.
        // It must never interpolate config values into a shell command.
        let handle = self.process.spawn(&artifact, config)
            .map_err(|_| SupervisorError::ProcessStartFailed)?;
        self.handle = Some(handle);
        Ok(())
    }

    pub fn stop(&mut self) -> Result<(), SupervisorError> {
        let Some(handle) = self.handle else {
            return Err(SupervisorError::ProcessNotRunning);
        };
        self.process.terminate(handle)
            .map_err(|_| SupervisorError::ProcessStopFailed)?;
        self.handle = None;
        Ok(())
    }

    /// Apply a resource-policy decision fail-closed.
    ///
    /// Until a platform controller exposes verified runtime thread control,
    /// ReduceLoad terminates the miner rather than treating XMRig's CPU hint
    /// as a hard cap. Stop also terminates and reaps through ProcessController.
    pub fn enforce_resource_decision(
        &mut self,
        decision: ResourceDecision,
    ) -> Result<SafetyActionResult, SupervisorError> {
        match decision {
            ResourceDecision::Continue => {
                if self.is_active()? {
                    Ok(SafetyActionResult::Continued)
                } else {
                    Ok(SafetyActionResult::NoProcess)
                }
            }
            ResourceDecision::ReduceLoad(_) | ResourceDecision::Stop(_) => {
                if self.handle.is_none() {
                    return Ok(SafetyActionResult::NoProcess);
                }
                self.stop()?;
                Ok(SafetyActionResult::Stopped)
            }
        }
    }

    pub fn into_parts(self) -> (V, P) {
        (self.verifier, self.process)
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::config::{MiningMode, ResourceLimits};
    use crate::monero_address::{test_mainnet_address, MoneroNetwork};

    const HASH: &str = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";

    struct TestVerifier { artifact: Result<VerifiedArtifact, SupervisorError>, calls: usize }
    impl ArtifactVerifier for TestVerifier {
        fn verify(&mut self, _policy: &ArtifactPolicy) -> Result<VerifiedArtifact, SupervisorError> {
            self.calls += 1;
            self.artifact.clone()
        }
    }

    #[derive(Default)]
    struct TestProcess { running: bool, spawn_calls: usize, stop_calls: usize }
    impl ProcessController for TestProcess {
        fn spawn(&mut self, _artifact: &VerifiedArtifact, _config: &MiningConfig) -> Result<ProcessHandle, SupervisorError> {
            self.spawn_calls += 1;
            self.running = true;
            Ok(ProcessHandle(7))
        }
        fn is_running(&mut self, _handle: ProcessHandle) -> Result<bool, SupervisorError> { Ok(self.running) }
        fn terminate(&mut self, _handle: ProcessHandle) -> Result<(), SupervisorError> {
            self.stop_calls += 1;
            self.running = false;
            Ok(())
        }
    }

    fn config(consent: bool) -> MiningConfig {
        MiningConfig {
            mode: MiningMode::Pool,
            pool_url: Some("stratum+tcp://pool.example:3333".into()),
            payout_address: test_mainnet_address(),
            network: MoneroNetwork::Mainnet,
            limits: ResourceLimits::default(),
            user_consented: consent,
        }
    }

    fn artifact() -> VerifiedArtifact {
        VerifiedArtifact {
            executable_path: "/app/bin/xmrig".into(),
            version: "pinned-test".into(),
            sha256: HASH.to_string(),
        }
    }

    fn supervisor() -> ProcessSupervisor<TestVerifier, TestProcess> {
        ProcessSupervisor::new(
            TestVerifier { artifact: Ok(artifact()), calls: 0 },
            TestProcess::default(),
            ArtifactPolicy { version: "pinned-test".into(), sha256: HASH.to_string() },
        ).unwrap()
    }

    #[test]
    fn verifies_pinned_artifact_before_spawn_and_stops() {
        let mut s = supervisor();
        s.start(&config(true), 4).unwrap();
        assert!(s.is_active().unwrap());
        s.stop().unwrap();
        assert!(!s.is_active().unwrap());
        let (v, p) = s.into_parts();
        assert_eq!(v.calls, 1);
        assert_eq!(p.spawn_calls, 1);
        assert_eq!(p.stop_calls, 1);
    }

    #[test]
    fn rejects_missing_consent_before_verification_or_spawn() {
        let mut s = supervisor();
        assert_eq!(s.start(&config(false), 4), Err(SupervisorError::InvalidConfiguration));
        let (v, p) = s.into_parts();
        assert_eq!(v.calls, 0);
        assert_eq!(p.spawn_calls, 0);
    }

    #[test]
    fn rejects_artifact_hash_mismatch() {
        let mut s = supervisor();
        let mut wrong = artifact();
        wrong.sha256 = "b".repeat(64);
        s.verifier.artifact = Ok(wrong);
        assert_eq!(s.start(&config(true), 4), Err(SupervisorError::ArtifactIdentityMismatch));
        assert_eq!(s.process.spawn_calls, 0);
    }

    #[test]
    fn rejects_duplicate_start() {
        let mut s = supervisor();
        s.start(&config(true), 4).unwrap();
        assert_eq!(s.start(&config(true), 4), Err(SupervisorError::ProcessAlreadyRunning));
        assert_eq!(s.process.spawn_calls, 1);
    }

    #[test]
    fn detects_process_exit_and_clears_handle() {
        let mut s = supervisor();
        s.start(&config(true), 4).unwrap();
        s.process.running = false;
        assert!(!s.is_active().unwrap());
        assert_eq!(s.stop(), Err(SupervisorError::ProcessNotRunning));
    }

    #[test]
    fn continue_decision_keeps_active_process_running() {
        let mut s = supervisor();
        s.start(&config(true), 4).unwrap();
        assert_eq!(
            s.enforce_resource_decision(crate::resource::ResourceDecision::Continue),
            Ok(SafetyActionResult::Continued)
        );
        assert!(s.is_active().unwrap());
        assert_eq!(s.process.stop_calls, 0);
    }

    #[test]
    fn reduce_load_decision_stops_until_runtime_throttling_is_supported() {
        let mut s = supervisor();
        s.start(&config(true), 4).unwrap();
        let decision = crate::resource::ResourceDecision::ReduceLoad(
            crate::resource::ResourceReductionReason::CpuLimitExceeded,
        );
        assert_eq!(s.enforce_resource_decision(decision), Ok(SafetyActionResult::Stopped));
        assert!(!s.is_active().unwrap());
        assert_eq!(s.process.stop_calls, 1);
    }

    #[test]
    fn critical_thermal_decision_stops_active_process() {
        let mut s = supervisor();
        s.start(&config(true), 4).unwrap();
        let decision = crate::resource::ResourceDecision::Stop(
            crate::resource::ResourceStopReason::ThermalCritical,
        );
        assert_eq!(s.enforce_resource_decision(decision), Ok(SafetyActionResult::Stopped));
        assert!(!s.is_active().unwrap());
        assert_eq!(s.process.stop_calls, 1);
    }

    #[test]
    fn safety_decision_without_process_is_a_noop() {
        let mut s = supervisor();
        let decision = crate::resource::ResourceDecision::Stop(
            crate::resource::ResourceStopReason::ThermalTelemetryUnavailable,
        );
        assert_eq!(s.enforce_resource_decision(decision), Ok(SafetyActionResult::NoProcess));
        assert_eq!(s.process.stop_calls, 0);
    }

    #[test]
    fn rejects_malformed_pinned_hash() {
        let policy = ArtifactPolicy { version: "v1".into(), sha256: "not-a-hash".into() };
        assert_eq!(ProcessSupervisor::new(
            TestVerifier { artifact: Ok(artifact()), calls: 0 },
            TestProcess::default(), policy
        ).err(), Some(SupervisorError::InvalidArtifactPolicy));
    }
}
