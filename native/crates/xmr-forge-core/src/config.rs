use std::fmt;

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
        Self {
            max_threads: 1,
            max_cpu_percent: 50,
            thermal_protection: true,
        }
    }
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct MiningConfig {
    pub mode: MiningMode,
    pub pool_url: Option<String>,
    /// Public receiving address only. Never store seed phrases or private keys.
    pub payout_address: String,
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
}

impl fmt::Display for ValidationError {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        write!(f, "{self:?}")
    }
}

impl std::error::Error for ValidationError {}

impl MiningConfig {
    pub fn validate(&self, logical_cores: u16) -> Result<(), ValidationError> {
        if !self.user_consented {
            return Err(ValidationError::ConsentRequired);
        }
        if self.limits.max_threads == 0
            || logical_cores == 0
            || self.limits.max_threads > logical_cores
        {
            return Err(ValidationError::InvalidThreadCount);
        }
        if !(10..=100).contains(&self.limits.max_cpu_percent) {
            return Err(ValidationError::InvalidCpuLimit);
        }
        if !self.limits.thermal_protection {
            return Err(ValidationError::ThermalProtectionRequired);
        }
        let address = self.payout_address.trim();
        if address.is_empty() || address.len() > 128 || address.chars().any(char::is_whitespace) {
            return Err(ValidationError::InvalidPayoutAddress);
        }
        if self.mode == MiningMode::Pool
            && self.pool_url.as_deref().unwrap_or("").trim().is_empty()
        {
            return Err(ValidationError::PoolUrlRequired);
        }
        Ok(())
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn valid_config() -> MiningConfig {
        MiningConfig {
            mode: MiningMode::Pool,
            pool_url: Some("stratum+tcp://pool.example:3333".into()),
            payout_address: "public-monero-address-placeholder".into(),
            limits: ResourceLimits::default(),
            user_consented: true,
        }
    }

    #[test]
    fn accepts_safe_explicit_pool_config() {
        assert!(valid_config().validate(4).is_ok());
    }

    #[test]
    fn rejects_start_without_explicit_consent() {
        let mut config = valid_config();
        config.user_consented = false;
        assert_eq!(config.validate(4), Err(ValidationError::ConsentRequired));
    }

    #[test]
    fn rejects_thread_count_above_hardware_capacity() {
        let mut config = valid_config();
        config.limits.max_threads = 5;
        assert_eq!(config.validate(4), Err(ValidationError::InvalidThreadCount));
    }

    #[test]
    fn rejects_disabled_thermal_protection() {
        let mut config = valid_config();
        config.limits.thermal_protection = false;
        assert_eq!(config.validate(4), Err(ValidationError::ThermalProtectionRequired));
    }

    #[test]
    fn rejects_pool_without_endpoint() {
        let mut config = valid_config();
        config.pool_url = None;
        assert_eq!(config.validate(4), Err(ValidationError::PoolUrlRequired));
    }
}
