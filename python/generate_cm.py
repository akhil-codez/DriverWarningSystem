import pandas as pd
import numpy as np
import tensorflow as tf
from sklearn.metrics import confusion_matrix
from python.train import process_data
from python.feature_extractor import apply_scaler

print("Processing data...")
X_df, y_true = process_data('data/sim_trips.csv')

print("Applying scaler...")
X_scaled = apply_scaler(X_df, 'models/scaler.pkl')

print("Loading TFLite model...")
interpreter = tf.lite.Interpreter(model_path='models/curve_detector.tflite')
interpreter.allocate_tensors()
input_index = interpreter.get_input_details()[0]['index']
output_index = interpreter.get_output_details()[0]['index']

print("Predicting...")
y_pred = []

# X_scaled might be a DataFrame from apply_scaler
if isinstance(X_scaled, pd.DataFrame):
    X_mat = X_scaled.values
else:
    X_mat = X_scaled

for i in range(len(X_mat)):
    input_data = np.array([X_mat[i]], dtype=np.float32)
    interpreter.set_tensor(input_index, input_data)
    interpreter.invoke()
    output_data = interpreter.get_tensor(output_index)
    y_pred.append(np.argmax(output_data))

print("\n---CONFUSION_MATRIX---")
cm = confusion_matrix(y_true, y_pred, labels=[0, 1, 2, 3])
for row in cm:
    print(",".join(map(str, row)))
print("----------------------")
