import os

path = r"c:\Users\akhia\Downloads\mini_project\driver_safety\android\DriverWarningApp\app\src\main\java\com\example\driverwarning\SensorService.kt"

if not os.path.exists(path):
    print("❌ File does not exist")
    exit()

with open(path, 'r', encoding='utf-8') as f:
    content = f.read()

old_block = """            if (curveStatus.severity != CurveSeverity.SAFE) {
                Log.i(TAG, "Curve Detector: ${curveStatus.msg}")
                if (curveStatus.severity == CurveSeverity.URGENT && fusedClass < AlertManager.CLASS_URGENT) {
                    fusedClass = AlertManager.CLASS_URGENT
                    fusedConfidence = 0.9f
                    displaySuffix = " (Curve)"
                } else if (curveStatus.severity == CurveSeverity.MILD && fusedClass < AlertManager.CLASS_MILD) {
                    fusedClass = AlertManager.CLASS_MILD
                    fusedConfidence = 0.8f
                    displaySuffix = " (Curve)"
                }
            }"""

new_block = """            if (curveStatus.severity != CurveSeverity.SAFE) {
                Log.i(TAG, "Curve Detector: ${curveStatus.msg}")
                displaySuffix = " (Curve Ahead)"
                if (currentSpeed >= 3.0f) {
                    if (curveStatus.severity == CurveSeverity.URGENT && fusedClass < AlertManager.CLASS_URGENT) {
                        fusedClass = AlertManager.CLASS_URGENT
                        fusedConfidence = 0.9f
                    } else if (curveStatus.severity == CurveSeverity.MILD && fusedClass < AlertManager.CLASS_MILD) {
                        fusedClass = AlertManager.CLASS_MILD
                        fusedConfidence = 0.8f
                    }
                }
            }"""

if old_block in content:
    content = content.replace(old_block, new_block)
    with open(path, 'w', encoding='utf-8') as f:
        f.write(content)
    print("✅ updated successfully")
else:
    print("❌ old_block not found precisely. Trying with standard trims.")
    # Try with stripping spaces just to ensure matching
    clean_content = content.replace('\r\n', '\n')
    if old_block.replace('\r\n', '\n') in clean_content:
         clean_content = clean_content.replace(old_block.replace('\r\n','\n'), new_block)
         with open(path, 'w', encoding='utf-8') as f:
             f.write(clean_content)
         print("✅ updated successfully with Normalized Line endings")
    else:
         print("❌ Fully failed to match block.")
