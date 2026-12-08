import React from "react";
import { Upload, CheckCircle, FileText, X } from "lucide-react";

export default function DocumentUpload({
  label,
  description,
  file,
  onChange,
  accept = "image/*,application/pdf",
}) {
  const [sizeError, setSizeError] = React.useState(null);

  const handleFileChange = (e) => {
    const selected = e.target.files?.[0];
    if (!selected) return;
    if (selected.size > 25 * 1024 * 1024) {
      setSizeError(`File "${selected.name}" is ${(selected.size / (1024 * 1024)).toFixed(1)} MB (max 25 MB).`);
      e.target.value = "";
      return;
    }
    setSizeError(null);
    if (onChange) {
      onChange(selected);
    }
  };

  return (
    <div className="space-y-1.5">
      <label className="kyc-field-label">{label}</label>
      {sizeError && <p className="kyc-text-fail text-xs">{sizeError}</p>}
      <div className="kyc-upload-dropzone">
        {file ? (
          <div className="kyc-upload-selected">
            <div className="flex items-center space-x-2 truncate">
              <FileText className="w-4 h-4 text-indigo-400 shrink-0" />
              <div className="truncate">
                <p className="kyc-upload-filename truncate">{file.name}</p>
                <p className="kyc-caption">{(file.size / 1024).toFixed(1)} KB</p>
              </div>
            </div>
            <div className="flex items-center gap-2 shrink-0">
              <span className="kyc-text-pass text-xs inline-flex items-center gap-1">
                <CheckCircle className="w-4 h-4" /> Ready
              </span>
              {onChange && (
                <button
                  type="button"
                  onClick={() => onChange(null)}
                  className="kyc-icon-clear-btn"
                  title="Remove file"
                >
                  <X className="w-3.5 h-3.5" />
                </button>
              )}
            </div>
          </div>
        ) : (
          <label className="kyc-upload-label">
            <Upload className="w-5 h-5 kyc-muted-icon mb-1" />
            <p className="kyc-upload-prompt">Click to select document</p>
            <p className="kyc-caption">{description || "JPG, PNG, or PDF up to 25MB"}</p>
            <input
              type="file"
              accept={accept}
              onChange={handleFileChange}
              className="hidden"
              style={{ display: "none" }}
            />
          </label>
        )}
      </div>
    </div>
  );
}
