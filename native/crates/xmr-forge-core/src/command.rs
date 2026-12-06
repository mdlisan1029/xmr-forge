//! Builds an argv vector for XMRig without invoking a shell.
//!
//! This is only a command specification. It does not launch a process and
//! does not claim to enforce an exact CPU percentage limit.

use std::ffi::OsString;
use std::path::PathBuf;

use crate::config::{MiningConfig, MiningMode};
use crate::supervisor::{SupervisorError, VerifiedArtifact};

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct CommandSpec {
    pub executable: PathBuf,
    pub args: Vec<OsString>,
}

impl CommandSpec {
    pub fn argv(&self) -> Vec<OsString> {
        let mut argv = Vec::with_capacity(self.args.len() + 1);
        argv.push(self.executable.as_os_str().to_owned());
        argv.extend(self.args.iter().cloned());
        argv
    }
}

/// Convert validated Pool settings into an XMRig argument vector.
///
/// P2Pool is intentionally rejected until its node and P2Pool topology is
/// configured explicitly. No fallback to a public pool is performed.
pub fn build_xmrig_command(
    artifact: &VerifiedArtifact,
    config: &MiningConfig,
    logical_cores: u16,
) -> Result<CommandSpec, SupervisorError> {
    config
        .validate(logical_cores)
        .map_err(|_| SupervisorError::InvalidConfiguration)?;

    if config.mode != MiningMode::Pool {
        return Err(SupervisorError::UnsupportedMiningMode);
    }

    let pool_url = config
        .pool_url
        .as_deref()
        .filter(|url| !url.trim().is_empty())
        .ok_or(SupervisorError::InvalidConfiguration)?;

    if artifact.executable_path.trim().is_empty() {
        return Err(SupervisorError::InvalidExecutablePath);
    }

    let mut args = Vec::with_capacity(10);
    args.push(OsString::from("--url"));
    args.push(OsString::from(pool_url));
    args.push(OsString::from("--user"));
    args.push(OsString::from(config.payout_address.as_str()));
    args.push(OsString::from("--pass"));
    args.push(OsString::from("x"));
    args.push(OsString::from("--threads"));
    args.push(OsString::from(config.limits.max_threads.to_string()));
    args.push(OsString::from("--cpu-max-threads-hint"));
    args.push(OsString::from(config.limits.max_cpu_percent.to_string()));
    args.push(OsString::from("--no-color"));

    Ok(CommandSpec {
        executable: PathBuf::from(&artifact.executable_path),
        args,
    })
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::config::ResourceLimits;
    use crate::monero_address::{test_mainnet_address, MoneroNetwork};

    fn artifact() -> VerifiedArtifact {
        VerifiedArtifact {
            executable_path: "/opt/xmr-forge/xmrig".into(),
            version: "pinned".into(),
            sha256: "a".repeat(64),
        }
    }

    fn config() -> MiningConfig {
        MiningConfig {
            mode: MiningMode::Pool,
            pool_url: Some("stratum+tcp://pool.example:3333".into()),
            payout_address: test_mainnet_address(),
            network: MoneroNetwork::Mainnet,
            limits: ResourceLimits::default(),
            user_consented: true,
        }
    }

    #[test]
    fn builds_argument_vector_with_explicit_thread_and_cpu_hints() {
        let spec = build_xmrig_command(&artifact(), &config(), 4).unwrap();
        let args: Vec<String> = spec.args.iter().map(|arg| arg.to_string_lossy().into_owned()).collect();
        let expected_address = config().payout_address;
        assert_eq!(spec.executable, PathBuf::from("/opt/xmr-forge/xmrig"));
        assert_eq!(args, vec![
            "--url", "stratum+tcp://pool.example:3333",
            "--user", expected_address.as_str(),
            "--pass", "x",
            "--threads", "1",
            "--cpu-max-threads-hint", "50",
            "--no-color",
        ]);
    }

    #[test]
    fn rejects_invalid_address_before_building_argv() {
        let mut cfg = config();
        cfg.payout_address = "address;touch/tmp/should-not-run".into();
        assert_eq!(build_xmrig_command(&artifact(), &cfg, 4), Err(SupervisorError::InvalidConfiguration));
    }

    #[test]
    fn rejects_p2pool_until_node_integration_exists() {
        let mut cfg = config();
        cfg.mode = MiningMode::P2Pool;
        assert_eq!(
            build_xmrig_command(&artifact(), &cfg, 4),
            Err(SupervisorError::UnsupportedMiningMode)
        );
    }

    #[test]
    fn rejects_missing_consent() {
        let mut cfg = config();
        cfg.user_consented = false;
        assert_eq!(
            build_xmrig_command(&artifact(), &cfg, 4),
            Err(SupervisorError::InvalidConfiguration)
        );
    }
}
