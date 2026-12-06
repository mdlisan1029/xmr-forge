use std::fmt;

use crate::monero_address::{validate_address, MoneroNetwork};

/// Mining topology. P2Pool requires a separately configured Monero node.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum MiningMode {
    Pool,
    P2Pool,
}

/// Resource limits are enforced by the native adapter, never by the website.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct ResourceLimits {
    pub max_threads: u16,
    pub max_cpu_percent: u8,
    /// Mandatory protection; callers cannot disable it.
    pub thermal_protection: bool,
}

impl Default for ResourceLimits {
    fn default() -> Self {
        Self { max_threads: 1, max_cpu_percent: 50, thermal_protection: true }
    }
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct MiningConfig {
    pub mode: MiningMode,
    pub pool_url: Option<String>,
    /// Public receiving address only. Never store seed phrases or private keys.
    pub payout_address: String,
    /// Network expected by the native validator.
    pub network: MoneroNetwork,
    pub limits: ResourceLimits,
    /// Must be true for every start request; no implicit/background start.
    pub user_consented: bool,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub enum ValidationError {
    ConsentRequired,
    InvalidThreadCount,
    InvalidCpuLimit,
    ThermalProtectionRequired,
    InvalidPayoutAddress,
    PoolUrlRequired,
    InvalidPoolUrl,
}

impl fmt::Display for ValidationError {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        write!(f, "{self:?}")
    }
}

impl std::error::Error for ValidationError {}

impl MiningConfig {
    pub fn validate(&self, logical_cores: u16) -> Result<(), ValidationError> {
        if !self.user_consented { return Err(ValidationError::ConsentRequired); }
        if self.limits.max_threads == 0 || logical_cores == 0 || self.limits.max_threads > logical_cores {
            return Err(ValidationError::InvalidThreadCount);
        }
        if !(10..=100).contains(&self.limits.max_cpu_percent) {
            return Err(ValidationError::InvalidCpuLimit);
        }
        if !self.limits.thermal_protection {
            return Err(ValidationError::ThermalProtectionRequired);
        }
        if !validate_address(self.payout_address.trim(), self.network) {
            return Err(ValidationError::InvalidPayoutAddress);
        }
        if self.mode == MiningMode::Pool {
            let pool = self.pool_url.as_deref().ok_or(ValidationError::PoolUrlRequired)?;
            validate_pool_url(pool).map_err(|_| ValidationError::InvalidPoolUrl)?;
        }
        Ok(())
    }
}

/// Accept only explicit Stratum TCP/TLS URLs with a host and explicit port.
pub fn validate_pool_url(input: &str) -> Result<(), ValidationError> {
    let parsed = url::Url::parse(input).map_err(|_| ValidationError::InvalidPoolUrl)?;
    if !matches!(parsed.scheme(), "stratum+tcp" | "stratum+ssl")
        || parsed.host_str().filter(|host| !host.is_empty()).is_none()
        || parsed.port().is_none()
        || !parsed.username().is_empty()
        || parsed.password().is_some()
        || !matches!(parsed.path(), "" | "/")
        || parsed.query().is_some()
        || parsed.fragment().is_some()
    {
        return Err(ValidationError::InvalidPoolUrl);
    }
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::monero_address::tests::make_test_address;

    fn valid_config() -> MiningConfig {
        MiningConfig {
            mode: MiningMode::Pool,
            pool_url: Some("stratum+tcp://pool.example:3333".into()),
            payout_address: make_test_address(MoneroNetwork::Mainnet, 18),
            network: MoneroNetwork::Mainnet,
            limits: ResourceLimits::default(),
            user_consented: true,
        }
    }

    #[test]
    fn accepts_valid_explicit_pool_config() { assert!(valid_config().validate(4).is_ok()); }

    #[test]
    fn rejects_start_without_explicit_consent() {
        let mut c = valid_config(); c.user_consented = false;
        assert_eq!(c.validate(4), Err(ValidationError::ConsentRequired));
    }

    #[test]
    fn rejects_thread_count_above_hardware_capacity() {
        let mut c = valid_config(); c.limits.max_threads = 5;
        assert_eq!(c.validate(4), Err(ValidationError::InvalidThreadCount));
    }

    #[test]
    fn rejects_disabled_thermal_protection() {
        let mut c = valid_config(); c.limits.thermal_protection = false;
        assert_eq!(c.validate(4), Err(ValidationError::ThermalProtectionRequired));
    }

    #[test]
    fn rejects_missing_pool_endpoint() {
        let mut c = valid_config(); c.pool_url = None;
        assert_eq!(c.validate(4), Err(ValidationError::PoolUrlRequired));
    }

    #[test]
    fn rejects_pool_url_with_wrong_scheme_or_missing_port() {
        assert_eq!(validate_pool_url("https://pool.example:3333"), Err(ValidationError::InvalidPoolUrl));
        assert_eq!(validate_pool_url("stratum+tcp://pool.example"), Err(ValidationError::InvalidPoolUrl));
    }

    #[test]
    fn rejects_pool_url_credentials_and_paths() {
        assert!(validate_pool_url("stratum+tcp://user:pass@pool.example:3333").is_err());
        assert!(validate_pool_url("stratum+tcp://pool.example:3333/path").is_err());
    }

    #[test]
    fn accepts_tls_pool_url() {
        assert!(validate_pool_url("stratum+ssl://pool.example:443").is_ok());
    }
}
