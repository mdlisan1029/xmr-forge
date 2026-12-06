//! Platform-independent safety and lifecycle contracts for XMR Forge.
//!
//! This crate deliberately does not bundle or launch a miner yet. Platform
//! adapters must implement EngineAdapter and enforce these validated settings.

pub mod artifact;
pub mod command;
pub mod config;
pub mod engine;
pub mod mock;
pub mod monero_address;
pub mod native_process;
pub mod resource;
pub mod supervisor;

pub use artifact::FileArtifactVerifier;
pub use command::{build_xmrig_command, CommandSpec};
pub use config::{validate_pool_url, MiningConfig, MiningMode, ResourceLimits, ValidationError};
pub use engine::{EngineAdapter, EngineError, EngineSnapshot, EngineState};
pub use mock::MockEngine;
pub use monero_address::MoneroNetwork;
pub use native_process::NativeProcessController;
pub use resource::{
    ResourceDecision, ResourceGuard, ResourceReductionReason, ResourceSample,
    ResourceStopReason, ThermalStatus,
};
pub use supervisor::{
    ArtifactPolicy, ArtifactVerifier, ProcessController, ProcessHandle, ProcessSupervisor,
    SupervisorError, VerifiedArtifact,
};
