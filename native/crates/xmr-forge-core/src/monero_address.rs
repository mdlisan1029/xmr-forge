//! Monero Base58 address checksum and network validation.
//!
//! This validates address encoding, checksum, address type, and selected
//! network. It does not prove that the address belongs to the user.

use sha3::{Digest, Keccak256};

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum MoneroNetwork {
    Mainnet,
    Testnet,
    Stagenet,
}

impl MoneroNetwork {
    fn prefixes(self) -> &'static [u8] {
        match self {
            Self::Mainnet => &[18, 19, 42],
            Self::Testnet => &[53, 54, 63],
            Self::Stagenet => &[24, 25, 36],
        }
    }
}

const ALPHABET: &[u8; 58] = b"123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz";
const ENCODED_BLOCK_LENGTHS: [usize; 9] = [0, 2, 3, 5, 6, 7, 9, 10, 11];

fn decoded_length(encoded_len: usize) -> Option<usize> {
    ENCODED_BLOCK_LENGTHS.iter().position(|&n| n == encoded_len).filter(|&n| n > 0)
}

fn decode_block(input: &[u8], output_len: usize, output: &mut Vec<u8>) -> bool {
    let mut value: u128 = 0;
    for byte in input {
        let Some(digit) = ALPHABET.iter().position(|&c| c == *byte) else { return false };
        value = match value.checked_mul(58).and_then(|v| v.checked_add(digit as u128)) {
            Some(v) => v,
            None => return false,
        };
    }
    let max = if output_len == 8 { u64::MAX as u128 } else { (1u128 << (output_len * 8)) - 1 };
    if value > max { return false; }
    let bytes = value.to_be_bytes();
    output.extend_from_slice(&bytes[16 - output_len..]);
    true
}

fn decode_monero_base58(input: &str) -> Option<Vec<u8>> {
    if input.is_empty() { return None; }
    let full_blocks = input.len() / 11;
    let remainder = input.len() % 11;
    let last_len = if remainder == 0 { 0 } else { decoded_length(remainder)? };
    let mut output = Vec::with_capacity(full_blocks * 8 + last_len);

    for block in input.as_bytes()[..full_blocks * 11].chunks_exact(11) {
        if !decode_block(block, 8, &mut output) { return None; }
    }
    if remainder > 0 && !decode_block(&input.as_bytes()[full_blocks * 11..], last_len, &mut output) {
        return None;
    }
    Some(output)
}

/// Return true only for a checksum-valid standard, integrated, or subaddress
/// encoded for the requested Monero network.
pub fn validate_address(address: &str, network: MoneroNetwork) -> bool {
    let Some(decoded) = decode_monero_base58(address) else { return false };
    if decoded.len() != 69 && decoded.len() != 77 { return false; }
    let Some((&prefix, body)) = decoded.split_first() else { return false };
    if !network.prefixes().contains(&prefix) { return false; }

    // Standard/subaddress payloads are 1 + 32 + 32 + 4 bytes.
    // Integrated addresses add an 8-byte payment ID.
    let expected_len = if prefix == 19 || prefix == 54 || prefix == 25 { 77 } else { 69 };
    if decoded.len() != expected_len { return false; }

    let checksum_start = decoded.len() - 4;
    let checksum = Keccak256::digest(&decoded[..checksum_start]);
    body.len() >= 4 && checksum[..4] == decoded[checksum_start..]
}

#[cfg(test)]
pub(crate) fn test_mainnet_address() -> String {
    tests::make_test_address(MoneroNetwork::Mainnet, 18)
}

#[cfg(test)]
mod tests {
    use super::*;

    fn encode_block(bytes: &[u8]) -> String {
        let mut value = 0u128;
        for b in bytes { value = (value << 8) | *b as u128; }
        let mut out = vec![b'1'; ENCODED_BLOCK_LENGTHS[bytes.len()]];
        for slot in out.iter_mut().rev() {
            *slot = ALPHABET[(value % 58) as usize];
            value /= 58;
        }
        assert_eq!(value, 0);
        String::from_utf8(out).unwrap()
    }

    pub(crate) fn make_test_address(network: MoneroNetwork, prefix: u8) -> String {
        let mut payload = vec![prefix];
        payload.extend((0..64).map(|n| (n as u8).wrapping_add(1)));
        if matches!(prefix, 19 | 54 | 25) { payload.extend([0x5a; 8]); }
        let checksum = Keccak256::digest(&payload);
        payload.extend_from_slice(&checksum[..4]);
        let _ = network;
        let mut encoded = String::new();
        for block in payload.chunks(8) { encoded.push_str(&encode_block(block)); }
        encoded
    }

    #[test]
    fn accepts_checksum_valid_mainnet_standard_address() {
        let address = make_test_address(MoneroNetwork::Mainnet, 18);
        assert!(validate_address(&address, MoneroNetwork::Mainnet));
    }

    #[test]
    fn rejects_wrong_network() {
        let address = make_test_address(MoneroNetwork::Mainnet, 18);
        assert!(!validate_address(&address, MoneroNetwork::Testnet));
    }

    #[test]
    fn rejects_corrupt_checksum_and_invalid_alphabet() {
        let address = make_test_address(MoneroNetwork::Mainnet, 18);
        let mut corrupt = address.into_bytes();
        let last = corrupt.len() - 1;
        corrupt[last] = if corrupt[last] == b'1' { b'2' } else { b'1' };
        assert!(!validate_address(std::str::from_utf8(&corrupt).unwrap(), MoneroNetwork::Mainnet));
        assert!(!validate_address("0OIl", MoneroNetwork::Mainnet));
    }

    #[test]
    fn accepts_integrated_address_shape_and_checksum() {
        let address = make_test_address(MoneroNetwork::Mainnet, 19);
        assert!(validate_address(&address, MoneroNetwork::Mainnet));
    }
}
