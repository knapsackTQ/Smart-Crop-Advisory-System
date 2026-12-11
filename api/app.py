import os
import re
from pathlib import Path
from flask import Flask, request, jsonify
import google.generativeai as genai
import joblib
import mysql.connector
import pandas as pd
from dotenv import load_dotenv

# ---------- Gemini chat ----------
PROJECT_ROOT = Path(__file__).resolve().parent.parent
MODELS_DIR = PROJECT_ROOT / "models"
load_dotenv(PROJECT_ROOT / ".env")
GEMINI_API_KEY = os.getenv("GEMINI_API_KEY")
if GEMINI_API_KEY:
    genai.configure(api_key=GEMINI_API_KEY)
MODEL_NAME = "models/gemini-2.5-pro"

app = Flask(__name__)

def clean_text(t: str) -> str:
    if not t:
        return ""
    t = t.replace("\\n", "\n")
    t = t.replace("`", "")
    t = re.sub(r"\n{3,}", "\n\n", t)
    return t.strip()

SYSTEM_STYLE = (
    "You are an agronomy advisor for small and marginal farmers. "
    "Answer briefly with clear steps and bullet points. "
    "Avoid escape characters and code blocks. "
    "No markdown fences or backticks."
)

@app.route("/chat", methods=["POST"])
def chat():
    if not GEMINI_API_KEY:
        return jsonify(error="GEMINI_API_KEY is not configured"), 503

    data = request.get_json(silent=True) or {}
    message = (data.get("message") or "").strip()
    if not message:
        return jsonify(error="No message provided"), 400

    prompt = f"{SYSTEM_STYLE}\n\nUser: {message}"
    try:
        model = genai.GenerativeModel(MODEL_NAME)
        resp = model.generate_content(prompt)
        text = getattr(resp, "text", None)
        if not text and getattr(resp, "candidates", None):
            parts = []
            for c in resp.candidates:
                if getattr(c, "content", None):
                    for p in getattr(c.content, "parts", []):
                        parts.append(str(getattr(p, "text", "") or p))
            text = "\n".join(parts)
        reply = clean_text(text or "")
        return jsonify(reply=reply)
    except Exception as e:
        return jsonify(error=str(e)), 500

@app.route("/test", methods=["GET"])
def test():
    return jsonify(reply="Line1\\nLine2")

# ---------- Crop model ----------
MODEL_PATH = MODELS_DIR / 'crop_rf_model.joblib'
ENC_PATH = MODELS_DIR / 'crop_label_encoder.joblib'
try:
    RF_MODEL = joblib.load(MODEL_PATH)
    LABELER = joblib.load(ENC_PATH)
    ACTIVE_MODEL_NAME = 'random_forest_v1'
    print("Crop model loaded.")
except Exception as e:
    RF_MODEL = None
    LABELER = None
    ACTIVE_MODEL_NAME = None
    print('Model load error:', e)

def get_db():
    return mysql.connector.connect(
        host=os.getenv('DB_HOST', 'localhost'),
        port=int(os.getenv('DB_PORT', '3306')),
        user=os.getenv('DB_USER', 'root'),
        password=os.getenv('DB_PASSWORD', ''),
        database=os.getenv('DB_NAME', 'cropsystem')
    )

@app.route('/recommend-crop', methods=['POST'])
def recommend_crop():
    if RF_MODEL is None or LABELER is None:
        return jsonify(error='Model not loaded. Train first.'), 500

    data = request.get_json(silent=True) or {}
    try:
        vals = [
            float(data['N']),
            float(data['P']),
            float(data['K']),
            float(data['temperature']),
            float(data['humidity']),
            float(data['ph']),
            float(data['rainfall'])
        ]
    except Exception:
        return jsonify(error='Provide numeric N,P,K,temperature,humidity,ph,rainfall'), 400

    X = pd.DataFrame([vals], columns=RF_MODEL.feature_names_in_)
    try:
        pred_idx = RF_MODEL.predict(X)[0]
        crop = LABELER.inverse_transform([pred_idx])[0]
    except Exception as e:
        return jsonify(error=f'Prediction failed: {e}'), 500

    # Log to MySQL (best-effort)
    try:
        con = get_db()
        with con.cursor() as cur:
            cur.execute(
                'INSERT INTO prediction_logs (N,P,K,temperature,humidity,ph,rainfall,predicted_crop,model_name) '
                'VALUES (%s,%s,%s,%s,%s,%s,%s,%s,%s)',
                (vals[0], vals[1], vals[2], vals[3], vals[4], vals[5], vals[6], crop, ACTIVE_MODEL_NAME)
            )
        con.commit()
        con.close()
    except Exception as e:
        print('Log insert failed:', e)

    return jsonify(recommended_crop=crop)

# ---------- Fertilizer model ----------
FERT_PATH = MODELS_DIR / 'fertilizer-model.joblib'
try:
    fert_bundle = joblib.load(FERT_PATH)
    FERT_MODEL = fert_bundle['model']
    FERT_SOIL = fert_bundle['le_soil']
    FERT_CROP = fert_bundle['le_crop']
    FERT_MODEL_NAME = 'fert_rf_v1'
    print("Fertilizer model loaded.")
    print("Soil classes:", list(FERT_SOIL.classes_))
    print("Crop classes:", list(FERT_CROP.classes_))
except Exception as e:
    FERT_MODEL = None
    FERT_SOIL = None
    FERT_CROP = None
    FERT_MODEL_NAME = None
    print('Fertilizer model load error:', e)

def norm_crop(s: str) -> str:
    # normalize crop names like "pigeonpeas" -> "Pigeonpeas"
    s = (s or "").strip().replace("_", " ")
    return s[:1].upper() + s[1:] if s else s

def safe_transform(le, value, fallback):
    try:
        return le.transform([value])[0]
    except Exception:
        try:
            return le.transform([fallback])[0]
        except Exception:
            # As a last resort, map to first class
            return le.transform([le.classes_[0]])[0]

@app.route('/recommend-fertilizer', methods=['POST'])
def recommend_fertilizer():
    if FERT_MODEL is None or FERT_SOIL is None or FERT_CROP is None:
        return jsonify(error='Fertilizer model not loaded. Train first.'), 500

    d = request.get_json(silent=True) or {}
    try:
        t = float(d['Temparature'])   # keep CSV spelling
        h = float(d['Humidity'])
        m = float(d['Moisture'])
        n = float(d['Nitrogen'])
        k = float(d['Potassium'])
        p = float(d['Phosphorous'])
        soil_raw = (d['Soil Type'] or "").strip()
        crop_raw = norm_crop(d['Crop Type'])
        soil = safe_transform(FERT_SOIL, soil_raw, 'Loamy')
        crop = safe_transform(FERT_CROP, crop_raw, FERT_CROP.classes_[0])
    except Exception as e:
        return jsonify(error=f'Provide all fields: Temparature, Humidity, Moisture, Soil Type, Crop Type, Nitrogen, Potassium, Phosphorous. Detail: {e}', got=d), 400

    X = pd.DataFrame(
        [[t, h, m, soil, crop, n, k, p]],
        columns=FERT_MODEL.feature_names_in_
    )
    try:
        pred = FERT_MODEL.predict(X)[0]
    except Exception as e:
        return jsonify(error=f'Fertilizer prediction failed: {e}'), 500

    # Optional DB log (minimal)
    try:
        con = get_db()
        with con.cursor() as cur:
            cur.execute(
                'INSERT INTO prediction_logs (N,P,K,temperature,humidity,ph,rainfall,predicted_crop,model_name) '
                'VALUES (%s,%s,%s,%s,%s,%s,%s,%s,%s)',
                (0,0,0,0,0,0,0,'[fert-only]', FERT_MODEL_NAME)
            )
        con.commit(); con.close()
    except Exception as e:
        print('Fertilizer log insert failed:', e)

    return jsonify(fertilizer=str(pred))


# ---------- Crop requirements ----------

CROP_REQ_PATH = MODELS_DIR / 'crop_requirements.joblib'
try:
    CROP_DF = joblib.load(CROP_REQ_PATH)
    print(f"Crop requirements loaded: {len(CROP_DF)} crops")
except Exception as e:
    CROP_DF = None
    print(f'Crop requirements load error: {e}')

@app.route('/crop-requirements', methods=['POST'])
def crop_requirements():
    if CROP_DF is None:
        return jsonify(error='Crop requirements data not loaded.'), 500

    data = request.get_json(silent=True) or {}
    crop_name = (data.get('crop_name') or '').strip()
    if not crop_name:
        return jsonify(error='Provide crop_name'), 400

    # Search for crop (case-insensitive)
    result = CROP_DF[CROP_DF['Crop'].str.lower() == crop_name.lower()]

    if result.empty:
        return jsonify(error=f'Crop \"{crop_name}\" not found in database'), 404

    row = result.iloc[0]
    response = {
        'crop': row['Crop'],
        'N_range': f"{row['N_min']}-{row['N_max']}",
        'P_range': f"{row['P_min']}-{row['P_max']}",
        'K_range': f"{row['K_min']}-{row['K_max']}",
        'Temperature_range': f"{row['Temp_min']}-{row['Temp_max']}°C",
        'Humidity_range': f"{row['Humidity_min']}-{row['Humidity_max']}%",
        'pH_range': f"{row['pH_min']}-{row['pH_max']}",
        'Rainfall_range': f"{row['Rain_min']}-{row['Rain_max']}mm",
        'Soil_Type': row['Soil_Type']
    }
    return jsonify(response)

if __name__ == "__main__":
    app.run(
        host=os.getenv("APP_HOST", "127.0.0.1"),
        port=int(os.getenv("APP_PORT", "5000")),
        debug=os.getenv("FLASK_DEBUG", "0").lower() in {"1", "true", "yes"}
    )






