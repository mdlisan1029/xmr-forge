use crate::config::MiningConfig;

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum EngineState {
    Unavailable,
    Stopped,
    Starting,
    Running,
    Stopping,
    Failed,
}

#[derive(Debug, Clone, PartialEq)]
pub struct EngineSnapshot {
    pub state: EngineState,
    pub hashrate_hs: Option<f64>,
    pub accepted_shares: u64,
    pub rejected_shares: u64,
    pub cpu_percent: Option<f32>,
    pub temperature_celsius: Option<f32>,
}

impl Default for EngineSnapshot {
    fn default() -> Self {
        Self {
            state: EngineState::Unavailable,
            hashrate_hs: None,
            accepted_shares: 0,
            rejected_shares: 0,
            cpu_percent: None,
            temperature_celsius: None,
        }
    }
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub enum EngineError {
    EngineNotInstalled,
    InvalidConfiguration,
    AlreadyRunning,
    NotRunning,
    StartupFailed,
    StopFailed,
}

/// Implemented separately by Android, Windows, and Linux adapters.
/// Implementations must validate config again at the trust boundary, spawn
/// only a verified engine binary, and terminate it when the user stops mining.
pub trait EngineAdapter {
    fn snapshot(&self) -> EngineSnapshot;
    fn start(&mut self, config: &MiningConfig, logical_cores: u16) -> Result<(), EngineError>;
    fn stop(&mut self) -> Result<(), EngineError>;
}
