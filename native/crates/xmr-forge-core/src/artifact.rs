//! File-backed SHA-256 verification for pinned native engine artifacts.

use crate::supervisor::{ArtifactPolicy, ArtifactVerifier, SupervisorError, VerifiedArtifact};
use sha2::{Digest, Sha256};
use std::fs::File;
use std::io::Read;
use std::path::{Path, PathBuf};

/// Verifies one application-configured executable path against a pinned digest.
/// The path must come from trusted local application configuration, not the web UI.
pub struct FileArtifactVerifier {
    executable_path: PathBuf,
}

impl FileArtifactVerifier {
    pub fn new(executable_path: impl Into<PathBuf>) -> Self {
        Self { executable_path: executable_path.into() }
    }

    fn digest_file(path: &Path) -> Result<String, SupervisorError> {
        let mut file = File::open(path).map_err(|_| SupervisorError::ArtifactVerificationFailed)?;
        let mut hasher = Sha256::new();
        let mut buffer = [0_u8; 64 * 1024];

        loop {
            let count = file.read(&mut buffer)
                .map_err(|_| SupervisorError::ArtifactVerificationFailed)?;
            if count == 0 {
                break;
            }
            hasher.update(&buffer[..count]);
        }

        Ok(format!("{:x}", hasher.finalize()))
    }
}

impl ArtifactVerifier for FileArtifactVerifier {
    fn verify(&mut self, policy: &ArtifactPolicy) -> Result<VerifiedArtifact, SupervisorError> {
        policy.validate()?;

        let canonical = self.executable_path.canonicalize()
            .map_err(|_| SupervisorError::ArtifactVerificationFailed)?;
        if !canonical.is_file() {
            return Err(SupervisorError::ArtifactVerificationFailed);
        }

        let actual_hash = Self::digest_file(&canonical)?;
        if !actual_hash.eq_ignore_ascii_case(&policy.sha256) {
            return Err(SupervisorError::ArtifactIdentityMismatch);
        }

        Ok(VerifiedArtifact {
            executable_path: canonical.to_string_lossy().into_owned(),
            version: policy.version.clone(),
            sha256: actual_hash,
        })
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::fs;
    use std::sync::atomic::{AtomicU64, Ordering};

    static NEXT_FILE: AtomicU64 = AtomicU64::new(1);

    fn temp_file(contents: &[u8]) -> PathBuf {
        let id = NEXT_FILE.fetch_add(1, Ordering::Relaxed);
        let path = std::env::temp_dir().join(format!(
            "xmr-forge-artifact-test-{}-{id}.bin",
            std::process::id()
        ));
        fs::write(&path, contents).unwrap();
        path
    }

    fn digest(contents: &[u8]) -> String {
        format!("{:x}", Sha256::digest(contents))
    }

    #[test]
    fn accepts_exact_pinned_file_and_returns_canonical_path() {
        let path = temp_file(b"test miner binary bytes");
        let mut verifier = FileArtifactVerifier::new(&path);
        let expected = digest(b"test miner binary bytes");
        let result = verifier.verify(&ArtifactPolicy {
            version: "test-release".into(),
            sha256: expected.clone(),
        }).unwrap();

        assert_eq!(result.sha256, expected);
        assert_eq!(result.version, "test-release");
        assert_eq!(Path::new(&result.executable_path), path.canonicalize().unwrap());
        fs::remove_file(path).unwrap();
    }

    #[test]
    fn rejects_changed_file_hash() {
        let path = temp_file(b"modified bytes");
        let mut verifier = FileArtifactVerifier::new(&path);
        let result = verifier.verify(&ArtifactPolicy {
            version: "test-release".into(),
            sha256: digest(b"original bytes"),
        });
        assert_eq!(result, Err(SupervisorError::ArtifactIdentityMismatch));
        fs::remove_file(path).unwrap();
    }

    #[test]
    fn rejects_missing_file() {
        let path = std::env::temp_dir().join("xmr-forge-does-not-exist.bin");
        let mut verifier = FileArtifactVerifier::new(path);
        let result = verifier.verify(&ArtifactPolicy {
            version: "test-release".into(),
            sha256: digest(b"anything"),
        });
        assert_eq!(result, Err(SupervisorError::ArtifactVerificationFailed));
    }
}
