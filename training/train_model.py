from pathlib import Path
import pandas as pd
from sklearn.model_selection import train_test_split
from sklearn.preprocessing import LabelEncoder
from sklearn.tree import DecisionTreeClassifier
from sklearn.ensemble import RandomForestClassifier
from sklearn.metrics import accuracy_score, classification_report
import joblib

project_root = Path(__file__).resolve().parent.parent
data_dir = project_root / 'data'
models_dir = project_root / 'models'
csv_path = data_dir / 'crop_data.csv'
df = pd.read_csv(csv_path)

required_cols = ['N','P','K','temperature','humidity','ph','rainfall','label']
missing = [c for c in required_cols if c not in df.columns]
if missing:
    raise ValueError(f"Missing columns in CSV: {missing}")

X = df[['N','P','K','temperature','humidity','ph','rainfall']]
y = df['label']
le = LabelEncoder()
y_enc = le.fit_transform(y)

X_train, X_test, y_train, y_test = train_test_split(X, y_enc, test_size=0.2, random_state=42, stratify=y_enc)

print('Training Decision Tree...')
dt = DecisionTreeClassifier(random_state=42)
dt.fit(X_train, y_train)

print('Training Random Forest...')
rf = RandomForestClassifier(n_estimators=200, random_state=42)
rf.fit(X_train, y_train)

for name, model in [('Decision Tree', dt), ('Random Forest', rf)]:
    y_pred = model.predict(X_test)
    acc = accuracy_score(y_test, y_pred)
    print(f"\n{name} accuracy: {acc:.3f}")
    print(classification_report(y_test, y_pred, target_names=le.classes_))

joblib.dump(rf, models_dir / 'crop_rf_model.joblib')
joblib.dump(le, models_dir / 'crop_label_encoder.joblib')
print(f'\nSaved: {models_dir / "crop_rf_model.joblib"} and {models_dir / "crop_label_encoder.joblib"}')
