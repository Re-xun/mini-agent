import React from "react";
import type { ToastMessage } from "../types/agent";

interface ToastRegionProps {
  toasts: ToastMessage[];
}

export const ToastRegion: React.FC<ToastRegionProps> = ({ toasts }) => {
  return (
    <div className="toast-region" role="status" aria-live="polite">
      {toasts.map((toast) => (
        <div
          key={toast.id}
          className={`toast${toast.isError ? " error" : ""}`}
        >
          {toast.text}
        </div>
      ))}
    </div>
  );
};
