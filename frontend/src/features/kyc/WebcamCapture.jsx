import React, { useState, useRef } from "react";
import { Camera, RefreshCw, Upload, CheckCircle } from "lucide-react";

export default function WebcamCapture({ onCapture, challenge = "EYE_BLINK" }) {
  const [streamActive, setStreamActive] = useState(false);
  const [capturedImage, setCapturedImage] = useState(null);
  const [permissionError, setPermissionError] = useState(null);
  const videoRef = useRef(null);

  const challengeLabel =
    challenge === "EYE_BLINK"
      ? "Look into camera and blink twice"
      : challenge === "SMILE_CHALLENGE"
      ? "Hold neutral face then smile naturally"
      : "Turn head slowly left to right";

  const startCamera = async () => {
    try {
      setPermissionError(null);
      const stream = await navigator.mediaDevices.getUserMedia({
        video: { width: 640, height: 480, facingMode: "user" },
      });
      if (videoRef.current) {
        videoRef.current.srcObject = stream;
        videoRef.current.play();
      }
      setStreamActive(true);
    } catch {
      setPermissionError("Camera access unavailable. You can upload a selfie photo directly.");
      setStreamActive(false);
    }
  };

  const stopCamera = () => {
    if (videoRef.current && videoRef.current.srcObject) {
      const tracks = videoRef.current.srcObject.getTracks();
      tracks.forEach((track) => track.stop());
      videoRef.current.srcObject = null;
    }
    setStreamActive(false);
  };

  const takeSnapshot = () => {
    if (!videoRef.current) return;
    const canvas = document.createElement("canvas");
    canvas.width = 640;
    canvas.height = 480;
    const ctx = canvas.getContext("2d");
    ctx.drawImage(videoRef.current, 0, 0, 640, 480);

    canvas.toBlob((blob) => {
      const file = new File([blob], "live_selfie.jpg", { type: "image/jpeg" });
      setCapturedImage(canvas.toDataURL("image/jpeg"));
      stopCamera();
      if (onCapture) onCapture(file);
    }, "image/jpeg");
  };

  const handleFileUpload = (e) => {
    const file = e.target.files?.[0];
    if (file) {
      const reader = new FileReader();
      reader.onload = () => {
        setCapturedImage(reader.result);
      };
      reader.readAsDataURL(file);
      if (onCapture) onCapture(file);
    }
  };

  const retake = () => {
    setCapturedImage(null);
    if (onCapture) onCapture(null);
    startCamera();
  };

  return (
    <div className="kyc-inner-box space-y-3">
      <div className="flex items-center justify-between gap-2 flex-wrap">
        <div>
          <h4 className="kyc-field-label" style={{ marginBottom: "2px" }}>Live Biometric Selfie &amp; Liveness</h4>
          <p className="kyc-caption">
            Challenge: <span className="kyc-accent-text font-semibold">{challengeLabel}</span>
          </p>
        </div>
        {capturedImage && (
          <span className="kyc-pill kyc-pill-pass inline-flex items-center gap-1">
            <CheckCircle className="w-3.5 h-3.5" /> Selfie Captured
          </span>
        )}
      </div>

      {capturedImage ? (
        <div className="space-y-3">
          <div className="kyc-selfie-preview">
            <img src={capturedImage} alt="Captured Selfie" className="w-full h-48 object-cover" />
          </div>
          <div className="flex justify-center">
            <button type="button" onClick={retake} className="secondary-button" style={{ fontSize: "12px", padding: "6px 12px" }}>
              <RefreshCw className="w-3.5 h-3.5" /> Retake Selfie
            </button>
          </div>
        </div>
      ) : streamActive ? (
        <div className="space-y-3">
          <div className="kyc-selfie-preview bg-black">
            <video ref={videoRef} className="w-full h-48 object-cover mirror" playsInline muted />
            <div className="kyc-live-badge">Live Feed</div>
          </div>
          <div className="flex justify-center gap-2">
            <button type="button" onClick={takeSnapshot} className="primary-button" style={{ fontSize: "12px", padding: "8px 14px" }}>
              <Camera className="w-4 h-4" /> Capture Snapshot
            </button>
            <button type="button" onClick={stopCamera} className="secondary-button" style={{ fontSize: "12px", padding: "8px 12px" }}>
              Cancel
            </button>
          </div>
        </div>
      ) : (
        <div className="kyc-upload-dropzone text-center space-y-3">
          <div className="flex justify-center gap-3 flex-wrap">
            <button type="button" onClick={startCamera} className="primary-button" style={{ fontSize: "12px", padding: "8px 14px" }}>
              <Camera className="w-4 h-4" /> Open Webcam
            </button>
            <label className="secondary-button cursor-pointer" style={{ fontSize: "12px", padding: "8px 14px", display: "inline-flex", alignItems: "center", gap: "6px" }}>
              <Upload className="w-4 h-4" /> Upload Photo
              <input
                type="file"
                accept="image/*"
                onChange={handleFileUpload}
                className="hidden"
                style={{ display: "none" }}
              />
            </label>
          </div>
          {permissionError && (
            <p className="text-xs text-amber-500 max-w-sm mx-auto">{permissionError}</p>
          )}
        </div>
      )}
    </div>
  );
}
