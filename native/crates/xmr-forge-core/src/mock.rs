//! In-memory adapter for UI development and lifecycle tests only.
//!
//! This adapter never starts a process, performs hashing, contacts a pool,
//! or reports fabricated telemetry. Do not ship it as a production miner.

use crate::config::MiningConfig;
use crate::engine::{EngineAdapter, EngineError, EngineSnapshot, EngineState};

#[derive(Debug, Default)]
pub struct MockEngine {
    snapshot: EngineSnapshot,
}

impl MockEngine {
    pub fn new() -> Self {
        Self {
            snapshot: EngineSnapshot {
                state: EngineState::Stopped,
                ..EngineSnapshot::default()
            },
        }
    }
}

impl EngineAdapter for MockEngine {
    fn snapshot(&self) -> EngineSnapshot {
        self.snapshot.clone()
    }

    fn start(&mut self, config: &MiningConfig, logical_cores: u16) -> Result<(), EngineError> {
        if self.snapshot.state == EngineState::Running
            || self.snapshot.state == EngineState::Starting
        {
            return Err(EngineError::AlreadyRunning);
        }

        config
            .validate(logical_cores)
            .map_err(|_| EngineError::InvalidConfiguration)?;

        // State-only simulation: no child process or hashing is performed.
        self.snapshot = EngineSnapshot {
            state: EngineState::Running,
            ..EngineSnapshot::default()
        };
        Ok(())
    }

    fn stop(&mut self) -> Result<(), EngineError> {
        if self.snapshot.state != EngineState::Running {
            return Err(EngineError::NotRunning);
        }

        self.snapshot = EngineSnapshot {
            state: EngineState::Stopped,
            ..EngineSnapshot::default()
        };
        Ok(())
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::config::{MiningMode, ResourceLimits};
    use crate::monero_address::{test_mainnet_address, MoneroNetwork};

    fn config(consented: bool) -> MiningConfig {
        MiningConfig {
            mode: MiningMode::Pool,
            pool_url: Some("stratum+tcp://pool.example:3333".into()),
            payout_address: test_mainnet_address(),
            network: MoneroNetwork::Mainnet,
            limits: ResourceLimits::default(),
            user_consented: consented,
        }
    }

    #[test]
    fn starts_only_after_validated_consent() {
        let mut engine = MockEngine::new();
        assert_eq!(engine.snapshot().state, EngineState::Stopped);
        engine.start(&config(true), 4).unwrap();
        assert_eq!(engine.snapshot().state, EngineState::Running);
    }

    #[test]
    fn rejects_start_without_consent() {
        let mut engine = MockEngine::new();
        assert_eq!(
            engine.start(&config(false), 4),
            Err(EngineError::InvalidConfiguration)
        );
        assert_eq!(engine.snapshot().state, EngineState::Stopped);
    }

    #[test]
    fn rejects_duplicate_start() {
        let mut engine = MockEngine::new();
        engine.start(&config(true), 4).unwrap();
        assert_eq!(
            engine.start(&config(true), 4),
            Err(EngineError::AlreadyRunning)
        );
    }

    #[test]
    fn stop_returns_engine_to_stopped_state() {
        let mut engine = MockEngine::new();
        engine.start(&config(true), 4).unwrap();
        engine.stop().unwrap();
        assert_eq!(engine.snapshot().state, EngineState::Stopped);
    }

    #[test]
    fn rejects_stop_when_not_running() {
        let mut engine = MockEngine::new();
        assert_eq!(engine.stop(), Err(EngineError::NotRunning));
    }

    #[test]
    fn never_fabricates_mining_telemetry() {
        let mut engine = MockEngine::new();
        engine.start(&config(true), 4).unwrap();
        let snapshot = engine.snapshot();
        assert_eq!(snapshot.hashrate_hs, None);
        assert_eq!(snapshot.cpu_percent, None);
        assert_eq!(snapshot.temperature_celsius, None);
        assert_eq!(snapshot.accepted_shares, 0);
        assert_eq!(snapshot.rejected_shares, 0);
    }
}
