# NetLogger Alpha

📡 Android network logging application for capturing detailed LTE/NR cellular data.

## Features

- **One-tap measurement capture** - Press the LOG button to capture all network data
- **Comprehensive cell data** via NetMonster Core library:
  - LTE PCell (Primary Cell) with full signal metrics
  - LTE SCells (Secondary Cells) for Carrier Aggregation
  - NR/5G cells (both NSA and SA modes)
  - Neighbor cells with PCI, band, and signal strength
  - Anchor cell identification for NR NSA
- **GPS location** with accuracy information
- **Multiple display modes** - Summary view and raw JSON
- **Local storage** - Save measurements as JSON files
- **Server-ready format** - JSON structure suitable for database upload

## Data Captured

### Network Information
- Network type (LTE, LTE-A, NR NSA, NR SA)
- Operator name and PLMN
- NR NSA connection state

### LTE Metrics
| Field | Description |
|-------|-------------|
| ECI | E-UTRAN Cell Identifier |
| eNB ID | eNodeB ID (derived from ECI) |
| PCI | Physical Cell ID (0-503) |
| TAC | Tracking Area Code |
| EARFCN | Frequency channel number |
| Band | LTE Band (1-71+) |
| RSRP | Reference Signal Received Power |
| RSRQ | Reference Signal Received Quality |
| RSSI | Received Signal Strength |
| SINR | Signal to Noise Ratio |
| CQI | Channel Quality Indicator |
| Timing Advance | Distance estimation |

### NR/5G Metrics
| Field | Description |
|-------|-------------|
| NCI | NR Cell Identifier |
| gNB ID | gNodeB ID (derived from NCI) |
| PCI | Physical Cell ID (0-1007) |
| NRARFCN | NR frequency channel |
| Band | NR Band (n1, n78, etc.) |
| SS-RSRP | Synchronization Signal RSRP |
| SS-RSRQ | Synchronization Signal RSRQ |
| SS-SINR | Synchronization Signal SINR |
| CSI-RSRP | Channel State Information RSRP |
| CSI-RSRQ | Channel State Information RSRQ |
| CSI-SINR | Channel State Information SINR |

### Location
- Latitude/Longitude (WGS84)
- Altitude
- Accuracy (meters)
- Speed and bearing
- Provider (GPS/Network)

## Requirements

- Android 10+ (API 29)
- Location permission
- Phone state permission

## Building

1. Open in Android Studio (Arctic Fox or newer)
2. Sync Gradle
3. Build and run on device

```bash
./gradlew assembleDebug
```

## JSON Output Format

```json
{
  "measurement_id": "uuid",
  "timestamp": 1706745600000,
  "timestamp_iso": "2024-02-01T00:00:00Z",
  "device_info": {
    "manufacturer": "Samsung",
    "model": "Galaxy S24",
    "android_version": "14",
    "sdk_version": 34
  },
  "location": {
    "latitude": 45.815399,
    "longitude": 15.966568,
    "accuracy": 10.5,
    "altitude": 125.0
  },
  "network_type": {
    "display_name": "NR NSA (5G Non-Standalone)",
    "is_nr_nsa": true,
    "is_lte_ca": true,
    "operator_name": "A1",
    "operator_plmn": "21901"
  },
  "lte_cells": {
    "pcell": {
      "pci": 123,
      "earfcn": 1300,
      "band": 3,
      "rsrp": -95,
      "rsrq": -11,
      "connection_status": "PRIMARY_SERVING"
    },
    "scells": [...],
    "neighbors": [...],
    "anchor_info": {
      "is_anchor": true,
      "anchor_band": 3
    }
  },
  "nr_cells": {
    "pcell": {
      "pci": 456,
      "nrarfcn": 627264,
      "band": 78,
      "ss_rsrp": -98,
      "ss_rsrq": -10,
      "connection_status": "SECONDARY_SERVING"
    },
    "scells": [],
    "neighbors": []
  }
}
```

## Storage Location

Measurements are saved to:
```
/data/data/com.netlogger.alpha/files/measurements/
```

Files:
- `measurement_YYYY-MM-DD_HHmmss.json` - Individual measurements
- `log_YYYY-MM-DD.jsonl` - Daily log (JSON Lines format)

## Dependencies

- [NetMonster Core](https://github.com/mroczis/netmonster-core) - Cellular data library
- Google Play Services Location - GPS provider
- Gson - JSON serialization
- AndroidX libraries

## License

MIT License

## Roadmap

- [ ] Server upload functionality
- [ ] Continuous logging mode
- [ ] Export to CSV
- [ ] Map visualization
- [ ] Signal strength graphs
