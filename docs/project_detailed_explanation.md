# Smart Road Early Warning System
## A Machine Learning Approach to Road Safety

---

## 1. Project Overview
The **Smart Road Early Warning System** is an Android application designed to enhance driver safety by detecting dangerous sharp curves in real-time. It fuses standard smartphone inertial sensor data (Accelerometer, Gyroscope) with GPS coordinates and analyzes the window using an on-device Machine Learning model to issue immediate haptic and visual drivers before entered high risk segments.

---

## 2. Core Working Principle
1. **Data Acquisition**: Reads standard smartphone sensors at **10Hz** frequency locally.
2. **Feature Extraction**: Buffers readings into **3-second sliding windows**. Updates mean speed and max gyration rates locally dynamically.
3. **On-Device Inference**: Feeds windows into an embedded **TensorFlow Lite** Sequential Model node natively.
4. **Context Fusion**: Connects route geometry nodes bounding forwards (using Google Maps Routes API) identifying preventative curve buffers before vehicle entry.
5. **Driver Notifications**: Cascades appropriate preventative vibrates levels overriding generic indicators safely preventing dangerous overlaps.

---

## 3. Libraries & Tech Stack

### Android (Application)
- **Kotlin**: Core application logic and background sensor listeners.
- **TensorFlow Lite**: Lightweight inference runner locally buffered directly inside memory addresses.
- **Google Maps SDK & Routes API**: Static node geometry lookup forwards overlays preventative scanning.
- **Android Location Services**: Continuously monitors bounding coordinates locking locks.

### Python (Data & Training)
- **TensorFlow / Keras**: Constructs neural meshes fitting dense nodes accurately during learning phases.
- **Pandas / NumPy**: Ingests multi-hour simulated frames cleaning rows before learning cascades.
- **Scikit-Learn**: Applies Standard Scalers matching input scale grids perfectly.
- **Matplotlib**: Generates evaluation review plots debugging coordinates correctly.

---

## 4. Codebase Architecture

### A. Python (Simulation & Training)
- **`python/simulate.py`**: Generates synthetic physics-compliant dataset frames fitting centripetal acceleration equations ($a = v^2 / r$).
- **`python/geo_utils.py`**: Calculates raw sphercial vectors outputs (Haversine & Bearing variables).
- **`python/feature_extractor.py`**: Extracts aggregated statistics (Max, Standard Deviations) from continuous windows scaling headers.
- **`python/train.py`**: Constructs Neural Network, fits dataset, and exports native `.tflite` model files directly.

### B. Android (Real-time Deployment)
- **`MainActivity.kt`**: Connects interface layers overlays triggering Visual Alarm views flashing Warning layouts transparently.
- **`SensorService.kt`**: Continuous background service managing asynchronous sensor buffers loops.
- **`FeatureExtractor.kt`**: Replicates the Python scaling logics calculating absolute magnitudes natively.
- **`RouteCalculator.kt`**: Coordinates synchronous async requests to `Routes API` node endpoints pulling Polylines ahead.
- **`CurveDetector.kt`**: Scans upcoming polyline arrays forward flags thresholds angle severity ahead properly.

---

## 5. Machine Learning Pipeline

### 1. Model Architecture
Consistent Sequential Neural Mesh configured with Dense scaling buffers:
- **Input**: Extracted aggregate vector stream length dimensions mapped.
- **Layer 1**: `Dense(32)`, Activation: `ReLU`
- **Layer 2**: `Dropout(0.2)` Regularization (prevents overfitting)
- **Layer 3**: `Dense(16)`, Activation: `ReLU`
- **Output**: `Dense(4)`, Activation: `Softmax`
  Outputs 4 state buckets classification: `Safe`, `Mild`, `Urgent`, `Hectic`

### 2. Labels & Precision Training
- Classification uses explicit speed x radii mathematical severity factors.
- Categorized using cross-entropy evaluation splits (80% Training / 20% Evaluation).
- Over-epoch optimization yields standard reliable inference rates capable of low edge CPU footprint loops accurately.

---

## 6. App Deployment Flows
1. **Asset embedding**: Scalar metadata outputs (`scaler.pkl` constants schema mapping strings) and `.tflite` node packages injected into the Android `assets/` bundle.
2. **Buffer synchronization**: Replicated continuous reading loads outputs directly without server headers node hops perfectly making it complete zero-cost standalone executable setup dynamically.
