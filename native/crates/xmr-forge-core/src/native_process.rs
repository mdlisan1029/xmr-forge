//! Direct OS process adapter for desktop builds.
//!
//! The executable is launched with std::process::Command and an argv vector;
//! no shell is involved. Unix builds request graceful SIGINT shutdown first,
//! then force-kill after a bounded grace period. Windows currently uses
//! std::process::Child::kill because CTRL_BREAK requires a console/process-group
//! strategy that is not yet implemented.

use std::collections::BTreeMap;
use std::path::Path;
use std::process::{Child, Command, Stdio};
#[cfg(unix)]
use std::thread;
use std::time::Duration;
#[cfg(unix)]
use std::time::Instant;

use crate::command::build_xmrig_command;
use crate::config::MiningConfig;
use crate::supervisor::{ProcessController, ProcessHandle, SupervisorError, VerifiedArtifact};

const GRACEFUL_STOP_TIMEOUT: Duration = Duration::from_secs(2);
const STOP_POLL_INTERVAL: Duration = Duration::from_millis(50);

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

    fn force_stop(child: &mut Child) -> Result<(), SupervisorError> {
        match child.try_wait() {
            Ok(Some(_)) => Ok(()),
            Ok(None) => {
                child.kill().map_err(|_| SupervisorError::ProcessStopFailed)?;
                child.wait().map_err(|_| SupervisorError::ProcessStopFailed)?;
                Ok(())
            }
            Err(_) => Err(SupervisorError::ProcessStopFailed),
        }
    }

    #[cfg(unix)]
    fn graceful_stop(child: &mut Child) -> Result<(), SupervisorError> {
        let pid = child.id() as libc::pid_t;
        // SAFETY: pid is obtained from the live Child owned by this controller.
        // SIGINT is sent only to that direct child process, never to a process group.
        let signal_result = unsafe { libc::kill(pid, libc::SIGINT) };
        if signal_result != 0 {
            return Self::force_stop(child);
        }

        let deadline = Instant::now() + GRACEFUL_STOP_TIMEOUT;
        loop {
            match child.try_wait() {
                Ok(Some(_status)) => return Ok(()),
                Ok(None) if Instant::now() < deadline => thread::sleep(STOP_POLL_INTERVAL),
                Ok(None) => return Self::force_stop(child),
                Err(_) => return Err(SupervisorError::ProcessStopFailed),
            }
        }
    }

    #[cfg(not(unix))]
    fn graceful_stop(child: &mut Child) -> Result<(), SupervisorError> {
        // Windows graceful CTRL_BREAK/Job Object handling is not implemented yet.
        Self::force_stop(child)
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
        // Keep ownership if stopping fails, so callers can retry instead of
        // dropping the Child handle while its process may still be alive.
        let Some(child) = self.children.get_mut(&handle.0) else {
            return Err(SupervisorError::ProcessNotRunning);
        };

        let result = match child.try_wait() {
            Ok(Some(_status)) => Ok(()),
            Ok(None) => Self::graceful_stop(child),
            Err(_) => Err(SupervisorError::ProcessStopFailed),
        };
        if result.is_ok() {
            self.children.remove(&handle.0);
        }
        result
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

    #[test]
    fn stop_timeout_is_bounded() {
        assert!(GRACEFUL_STOP_TIMEOUT <= Duration::from_secs(5));
        assert!(STOP_POLL_INTERVAL < GRACEFUL_STOP_TIMEOUT);
    }
}
