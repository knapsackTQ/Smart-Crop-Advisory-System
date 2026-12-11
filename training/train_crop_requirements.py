from pathlib import Path
import pandas as pd
import joblib

project_root = Path(__file__).resolve().parent.parent
data_dir = project_root / 'data'
models_dir = project_root / 'models'
df = pd.read_csv(data_dir / 'indian_crop_ranges_expanded.csv')

joblib.dump(df, models_dir / 'crop_requirements.joblib')
print("Crop requirements data saved to crop_requirements.joblib")
print(f"Loaded {len(df)} crops")
