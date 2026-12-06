export type MiningMode = "pool" | "p2pool";
export type MiningState = "disconnected" | "idle" | "starting" | "running" | "paused" | "stopping" | "error";
export type ThermalState = "unknown" | "normal" | "elevated" | "high" | "critical";

export interface DeviceInfo {
  deviceName: string | null;
  platform: string | null;
  osVersion: string | null;
  cpuModel: string | null;
  logicalProcessors: number | null;
  totalMemoryBytes: number | null;
  temperatureCelsius: number | null;
  thermalState: ThermalState;
}

export interface MiningStatistics {
  currentHashrateHps: number | null;
  averageHashrateHps: number | null;
  highestHashrateHps: number | null;
  acceptedShares: number;
  rejectedShares: number;
  uptimeSeconds: number;
  source: "native-engine" | "demo" | "unavailable";
}

export interface MiningStatus {
  state: MiningState;
  mode: MiningMode | null;
  engineVersion: string | null;
  connected: boolean;
  message: string;
}

export interface MiningPreferences {
  cpuThreads: number;
  cpuUsageLimitPercent: number;
  thermalProtectionEnabled: boolean;
  soundEnabled: boolean;
}

export interface NativeEngine {
  getStatus(): Promise<MiningStatus>;
  getDeviceInfo(): Promise<DeviceInfo>;
  getStatistics(): Promise<MiningStatistics>;
  startMining(): Promise<void>;
  stopMining(): Promise<void>;
}
