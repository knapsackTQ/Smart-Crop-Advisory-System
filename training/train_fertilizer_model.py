from pathlib import Path
import pandas as pd
from sklearn.ensemble import RandomForestClassifier
from sklearn.preprocessing import LabelEncoder
import joblib

project_root = Path(__file__).resolve().parent.parent
data_dir = project_root / "data"
models_dir = project_root / "models"
df = pd.read_csv(data_dir / "Fertilizer Prediction.csv")
df.columns = [c.strip() for c in df.columns]

feature_cols = ['Temparature', 'Humidity', 'Moisture', 'Soil Type', 'Crop Type', 'Nitrogen', 'Potassium', 'Phosphorous']
target_col = 'Fertilizer Name'

le_soil = LabelEncoder()
le_crop = LabelEncoder()
df['Soil Type'] = le_soil.fit_transform(df['Soil Type'].astype(str))
df['Crop Type'] = le_crop.fit_transform(df['Crop Type'].astype(str))

X = df[feature_cols]
y = df[target_col]

clf = RandomForestClassifier(n_estimators=120, random_state=42)
clf.fit(X, y)

joblib.dump(
    {'model': clf, 'le_soil': le_soil, 'le_crop': le_crop},
    models_dir / 'fertilizer-model.joblib'
)

print(f'Model exported as {models_dir / "fertilizer-model.joblib"}')
