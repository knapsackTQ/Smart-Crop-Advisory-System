# Smart Crop Advisory System

A local crop-advisory application that turns manually entered soil nutrients and
weather conditions into crop and fertilizer suggestions. A Java desktop client
uses a Python ML API so the UI and model-serving code can use the tools best
suited to each layer.

## Problem statement

Choosing suitable crops and fertilizer requires relating soil nutrient values
and local weather conditions to agronomic requirements. This prototype provides
a desktop form and API that turn those measurements into model-based suggestions
and reference ranges.

## Key features

- Predicts a crop from nitrogen, phosphorus, potassium, temperature, humidity,
  pH, and rainfall.
- Suggests fertilizer from temperature, humidity, moisture, soil type, crop
  type, and NPK values.
- Looks up stored nutrient, climate, pH, rainfall, and soil ranges by crop name.
- Offers an agronomy chat endpoint backed by Gemini when `GEMINI_API_KEY` is
  configured.
- Provides a Java Swing interface for login/registration, recommendations,
  saved-history dashboard, crop requirements, and chat.
- Uses MySQL for desktop account/history data and best-effort API prediction
  logging.

This version accepts measurements through the desktop form or API. It does not
include IoT sensors, automatic data collection, or device integration.

## Architecture and data flow

```mermaid
flowchart LR
    User[Farmer / user] --> Swing[Java Swing desktop client]
    Swing -->|HTTP JSON| API[Flask API]
    Swing -->|JDBC: accounts, saved recommendations, dashboard| DB[(MySQL cropsystem)]

    API -->|crop inputs| CropRF[Crop Random Forest]
    CropRF --> CropLabels[Crop label encoder]
    API -->|fertilizer inputs| FertRF[Fertilizer Random Forest]
    FertRF --> FeatureLabels[Soil and crop label encoders]
    API -->|crop name| Requirements[Crop requirements DataFrame]
    API -->|chat prompt| Gemini[Gemini API]
    API -->|best-effort prediction logs| DB

    CropCSV[crop_data.csv] --> CropTraining[Crop training script]
    FertCSV[Fertilizer Prediction.csv] --> FertTraining[Fertilizer training script]
    RangeCSV[indian_crop_ranges_expanded.csv] --> RangeTraining[Requirements preparation script]
    CropTraining --> Models[(models/*.joblib)]
    FertTraining --> Models
    RangeTraining --> Models
    Models --> API
```

### Request paths

| Method and route | Input | Result |
| --- | --- | --- |
| `GET /test` | None | Small response for checking the API route |
| `POST /recommend-crop` | `N`, `P`, `K`, `temperature`, `humidity`, `ph`, `rainfall` | `recommended_crop` |
| `POST /recommend-fertilizer` | `Temparature`, `Humidity`, `Moisture`, `Soil Type`, `Crop Type`, `Nitrogen`, `Potassium`, `Phosphorous` | `fertilizer` |
| `POST /crop-requirements` | `crop_name` | Stored ranges and soil type |
| `POST /chat` | `message` | Gemini-generated `reply`; requires an API key |

### Code walkthrough

#### Java desktop client

[`java/src/SmartCropAdvisory.java`](java/src/SmartCropAdvisory.java) is the
desktop entry point and UI controller.

1. `main` selects the cross-platform Swing look and feel, creates the login
   dialog on Swing's Event Dispatch Thread, and opens the main window after
   successful login.
2. `databaseUrl`, `databaseUser`, and `databasePassword` read MySQL settings
   from environment variables, with local connection defaults for host, port,
   and schema.
3. `LoginDialog.validateLogin` checks a username using a parameterized JDBC
   query. `RegisterDialog.registerUser` checks for an existing username and
   inserts a new account.
4. The `SmartCropAdvisory` constructor creates the Recommendation, Dashboard,
   and Crop Requirements tabs. Selecting Dashboard triggers
   `reloadDashboardData`.
5. `makeRecommendationPanel` validates the numeric form fields, posts crop
   features to `/recommend-crop`, estimates moisture from humidity and rainfall
   using `clamp(0.5 * humidity + 0.3 * min(100, rainfall / 2), 0, 100)`, then
   posts the fertilizer inputs to `/recommend-fertilizer`. This is a UI
   heuristic, not a sensor reading or a trained moisture model. The panel
   displays results and calls `saveRecommendationToDB`.
6. `makeCropRequirementsPanel` posts a crop name to `/crop-requirements` and
   displays the returned ranges. `openChatDialog` sends chat messages to `/chat`.
7. `reloadDashboardData` uses `SwingWorker` so the JDBC query does not block the
   Swing event thread. UI updates from background request threads are dispatched
   with `SwingUtilities.invokeLater`.
8. `showHelpDialog` and `makeIconLabel` provide help text and image-backed
   labels. `TestMySQL.java` is a separate manual database connectivity probe.

The UI uses Java's built-in `HttpURLConnection` and JDBC APIs, so it does not
need an additional HTTP or ORM library. The MySQL Connector/J jar is in `lib/`.

#### Python API

[`api/app.py`](api/app.py) loads `.env` from the repository root and loads the
three serialized model/data artifacts once when the module starts.

- `recommend_crop` validates numeric input, builds a Pandas row with the
  trained feature names, predicts with the crop Random Forest, decodes the class
  through the saved label encoder, and attempts a best-effort MySQL log insert.
- `recommend_fertilizer` validates the submitted values, encodes soil and crop
  categories with saved label encoders, calls the fertilizer model, and returns
  its predicted label. Unknown categories currently fall back to a known
  encoder value.
- `crop_requirements` performs a case-insensitive lookup in the preloaded
  requirements DataFrame and returns the matching ranges.
- `chat` applies the configured agronomy response style, calls Gemini, and
  `clean_text` normalizes escaped newlines and removes code fences.
- `get_db` centralizes connection settings from `DB_HOST`, `DB_PORT`, `DB_NAME`,
  `DB_USER`, and `DB_PASSWORD`.

#### Model preparation

- `training/train_model.py` checks the crop dataset columns, performs a
  stratified 80/20 split, evaluates a Decision Tree and a 200-tree Random
  Forest, then saves the Random Forest and target label encoder.
- `training/train_fertilizer_model.py` label-encodes soil and crop features,
  trains a 120-tree Random Forest, and saves the model with both encoders.
- `training/train_crop_requirements.py` serializes the crop-range CSV as a
  DataFrame for the API.

The Random Forests are appropriate baselines for the project's tabular data and
can represent non-linear feature interactions. Fixed random seeds make the
training split and estimators repeatable. Label encoding is simple and matches
the current model artifacts, but it gives category labels an arbitrary numeric
ordering; one-hot encoding would be worth evaluating before retraining for a
production model.

## Project structure

```text
.
|-- api/
|   `-- app.py
|-- data/
|   |-- crop_data.csv
|   |-- Fertilizer Prediction.csv
|   `-- indian_crop_ranges_expanded.csv
|-- java/
|   `-- src/
|       |-- SmartCropAdvisory.java
|       `-- TestMySQL.java
|-- lib/
|   `-- mysql-connector-j-9.4.0.jar
|-- models/
|   |-- crop_label_encoder.joblib
|   |-- crop_requirements.joblib
|   |-- crop_rf_model.joblib
|   `-- fertilizer-model.joblib
|-- resources/
|   `-- *.png
|-- tests/
|   `-- test_api.py
|-- training/
|   |-- train_crop_requirements.py
|   |-- train_fertilizer_model.py
|   `-- train_model.py
|-- .env.example
|-- .gitignore
|-- README.md
`-- requirements.txt
```

## Technology

- **Languages:** Java 11+, Python 3.11+
- **Desktop:** Swing, JDBC, MySQL Connector/J
- **API:** Flask, `google-generativeai`, `python-dotenv`
- **Machine learning/data:** scikit-learn, Pandas, NumPy, Joblib
- **Database:** MySQL
- **Model algorithms:** Random Forest for crop and fertilizer prediction;
  Decision Tree is also evaluated by the crop training script

## Local setup and execution

Commands below assume a PowerShell terminal opened at the repository root.

### 1. Configure Python and the API

Python 3.11+ and JDK 11+ are required. Create the virtual environment and
install the pinned Python dependencies:

```powershell
py -3.13 -m venv .venv
.\.venv\Scripts\Activate.ps1
python -m pip install --upgrade pip
python -m pip install -r requirements.txt
Copy-Item .env.example .env
```

Edit `.env` and set `GEMINI_API_KEY` and the MySQL connection variables. The API
can start without a Gemini key, but `/chat` will return HTTP 503 until one is
configured. Start the API in this terminal:

```powershell
python .\api\app.py
```

It listens on `127.0.0.1:5000` by default. `APP_HOST`, `APP_PORT`, and
`FLASK_DEBUG` can override the defaults.

### 2. Build and launch the Java client

Open a second PowerShell terminal at the repository root and load the variables
from `.env` into that process:

```powershell
Get-Content .env | ForEach-Object {
    if ($_ -match '^\s*([^#=]+)\s*=\s*(.*)\s*$') {
        [Environment]::SetEnvironmentVariable($matches[1], $matches[2], 'Process')
    }
}
New-Item -ItemType Directory -Force .\out | Out-Null
javac --release 11 -Xlint:deprecation -Werror -cp ".\lib\*" -d .\out `
    .\java\src\SmartCropAdvisory.java .\java\src\TestMySQL.java
java -cp ".\out;.\lib\*" SmartCropAdvisory
```

Run the commands from the repository root because the desktop client loads its
images from `resources/`.

### 3. Run tests

With the virtual environment active:

```powershell
python -m unittest discover -s tests -v
```

The tests use the bundled model artifacts and stub database logging; they do
not require a running MySQL server or make a Gemini API call.

### Optional: retrain models

These scripts overwrite the corresponding `.joblib` files under `models/`:

```powershell
python .\training\train_model.py
python .\training\train_fertilizer_model.py
python .\training\train_crop_requirements.py
```

## Sample API exchange

`POST /recommend-crop` with:

```json
{
  "N": 90,
  "P": 42,
  "K": 43,
  "temperature": 20.8,
  "humidity": 82,
  "ph": 6.5,
  "rainfall": 202.9
}
```

Returned by the bundled model during the local smoke test:

```json
{"recommended_crop": "rice"}
```

The same smoke test returned `{"fertilizer":"Urea"}` for a valid fertilizer
request and `{"crop":"Rice", ...}` for a case-insensitive crop-requirements
lookup.

## Current limitations

- No MySQL schema or migration script is included. The code expects the
  `cropsystem` schema and `users`, `recommendations`, `prediction_logs`, and
  `crop_recommendation` tables.
- Desktop account registration currently stores user passwords as entered and
  compares them directly at login. Do not use real accounts or deploy this
  authentication flow without adding password hashing and a migration plan.
- API database logging is best-effort; crop/fertilizer inference can still
  return a prediction when logging fails. Desktop login and history do require
  a correctly configured database.
