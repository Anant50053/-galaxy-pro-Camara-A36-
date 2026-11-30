from fastapi import FastAPI, File, Form, UploadFile
from fastapi.responses import Response
import cv2
import numpy as np

app = FastAPI(title="Galaxy A36 Cloud AI Enhancer")


@app.post("/enhance")
async def enhance_image(
    file: UploadFile = File(...),
    zoom_ratio: float = Form(1.0),
    auto_lighting: bool = Form(True),
):
    raw_bytes = await file.read()
    np_arr = np.frombuffer(raw_bytes, np.uint8)
    img = cv2.imdecode(np_arr, cv2.IMREAD_COLOR)
    if img is None:
        return Response(content=b"Invalid image", status_code=400)

    if auto_lighting:
        lab = cv2.cvtColor(img, cv2.COLOR_BGR2LAB)
        l_ch, a_ch, b_ch = cv2.split(lab)
        clahe = cv2.createCLAHE(clipLimit=2.2, tileGridSize=(8, 8))
        l_enhanced = clahe.apply(l_ch)
        merged = cv2.merge((l_enhanced, a_ch, b_ch))
        img = cv2.cvtColor(merged, cv2.COLOR_LAB2BGR)

    if zoom_ratio >= 2.0:
        img = cv2.fastNlMeansDenoisingColored(img, None, 5, 5, 7, 21)
        h, w = img.shape[:2]
        img = cv2.resize(img, (w * 2, h * 2), interpolation=cv2.INTER_LANCZOS4)

    gaussian = cv2.GaussianBlur(img, (0, 0), 1.5)
    img = cv2.addWeighted(img, 1.35, gaussian, -0.35, 0)

    ok, encoded = cv2.imencode(".jpg", img, [int(cv2.IMWRITE_JPEG_QUALITY), 96])
    if not ok:
        return Response(content=b"Encode failed", status_code=500)

    return Response(content=encoded.tobytes(), media_type="image/jpeg")
