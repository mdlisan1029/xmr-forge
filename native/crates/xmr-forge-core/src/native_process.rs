//! Direct OS process adapter for desktop builds.
//!
//! The executable is launched with std::process::Command and an argv vector;
//! no shell is involved. This first adapter provides deterministic process
//! ownership and stop semantics. Hard CPU quotas, OS job/cgroup limits, and
//! graceful signal delivery are platform-specific follow-up work.

use std::collections::BTreeMap;
use std::path::Path;
use std::process::{Child, Command, Stdio};

use crate::command::build_xmrig_command;
use crate::config::MiningConfig;
use crate::supervisor::{ProcessController, ProcessHandle, SupervisorError, VerifiedArtifact};

#[derive(Default)]
pub struct NativeProcessController {
    children: BTreeMap<u64, Child>,
}

impl NativeProcessController {
    pub fn new() -> Self {
        Self::default()
    }

    fn reap_if_exited(&mut self, id: u64) -> Result<bool, SupervisorError> {
        let Some(child) = self.children.get_mut(&id) else {
            return Ok(false);
        };
        match child.try_wait() {
            Ok(Some(_status)) => {
                self.children.remove(&id);
                Ok(false)
            }
            Ok(None) => Ok(true),
            Err(_) => Err(SupervisorError::ProcessStatusFailed),
        }
    }
}

impl ProcessController for NativeProcessController {
    fn spawn(
        &mut self,
        artifact: &VerifiedArtifact,
        config: &MiningConfig,
    ) -> Result<ProcessHandle, SupervisorError> {
        let path = Path::new(&artifact.executable_path);
        if !path.is_absolute() || !path.is_file() {
            return Err(SupervisorError::InvalidExecutablePath);
        }

        let cores = std::thread::available_parallelism()
            .map(|count| count.get().min(u16::MAX as usize) as u16)
            .unwrap_or(1);
        let spec = build_xmrig_command(artifact, config, cores)?;

        // Clear inherited environment and never pass a shell command string.
        // XMRig receives only explicit argv values and has no interactive stdin.
        let mut command = Command::new(&spec.executable);
        command
            .args(&spec.args)
            .env_clear()
            .stdin(Stdio::null())
            .stdout(Stdio::null())
            .stderr(Stdio::null());

        if let Some(parent) = spec.executable.parent() {
            command.current_dir(parent);
        }

        let child = command.spawn().map_err(|_| SupervisorError::ProcessStartFailed)?;
        let id = u64::from(child.id());
        if self.children.insert(id, child).is_some() {
            return Err(SupervisorError::ProcessStartFailed);
        }
        Ok(ProcessHandle(id))
    }

    fn is_running(&mut self, handle: ProcessHandle) -> Result<bool, SupervisorError> {
        self.reap_if_exited(handle.0)
    }

    fn terminate(&mut self, handle: ProcessHandle) -> Result<(), SupervisorError> {
        let Some(mut child) = self.children.remove(&handle.0) else {
            return Err(SupervisorError::ProcessNotRunning);
        };

        match child.try_wait() {
            Ok(Some(_status)) => Ok(()),
            Ok(None) => {
                child.kill().map_err(|_| SupervisorError::ProcessStopFailed)?;
                child.wait().map_err(|_| SupervisorError::ProcessStopFailed)?;
                Ok(())
            }
            Err(_) => Err(SupervisorError::ProcessStopFailed),
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn controller_starts_with_no_owned_children() {
        let controller = NativeProcessController::new();
        assert!(controller.children.is_empty());
    }
}
