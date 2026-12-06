//! Platform-independent safety and lifecycle contracts for XMR Forge.
//!
//! This crate deliberately does not bundle or launch a miner yet. Platform
//! adapters must implement EngineAdapter and enforce these validated settings.

pub mod artifact;
pub mod config;
pub mod command;
pub mod engine;
pub mod mock;
pub mod monero_address;
pub mod native_process;
pub mod supervisor;

pub use artifact::FileArtifactVerifier;
pub use command::{build_xmrig_command, CommandSpec};
pub use config::{validate_pool_url, MiningConfig, MiningMode, ResourceLimits, ValidationError};
pub use monero_address::MoneroNetwork;
pub use engine::{EngineAdapter, EngineError, EngineSnapshot, EngineState};
pub use mock::MockEngine;
pub use native_process::NativeProcessController;\npub use resource::{CpuLimitExceededOrTelemetryMissing, ResourceDecision, ResourceGuard, ResourceSample, ResourceStopReason, ThermalStatus};
pub use supervisor::{ArtifactPolicy, ArtifactVerifier, ProcessController, ProcessHandle, ProcessSupervisor, SupervisorError, VerifiedArtifact};
