import { useCallback, useEffect, useState } from "react";
import type { ColorSchemePreference } from "../types/agent";

const STORAGE_KEY = "color-scheme";

function readStoredScheme(): ColorSchemePreference {
  try {
    const val = localStorage.getItem(STORAGE_KEY);
    if (val === "light" || val === "dark") {
      return val;
    }
  } catch {
    // Ignore storage access errors
  }
  return "light dark";
}

function syncMetaColorScheme(scheme: ColorSchemePreference): void {
  const meta = document.querySelector<HTMLMetaElement>('meta[name="color-scheme"]');
  if (meta) {
    meta.content = scheme;
  }
}

export function useColorScheme() {
  const [scheme, setSchemeState] = useState<ColorSchemePreference>(() => {
    const initial = readStoredScheme();
    syncMetaColorScheme(initial);
    return initial;
  });

  const [systemPrefersDark, setSystemPrefersDark] = useState<boolean>(() => {
    if (typeof window === "undefined" || !window.matchMedia) return false;
    return window.matchMedia("(prefers-color-scheme: dark)").matches;
  });

  const updateScheme = useCallback((next: ColorSchemePreference) => {
    setSchemeState(next);
    syncMetaColorScheme(next);
    try {
      if (next === "light dark") {
        localStorage.removeItem(STORAGE_KEY);
      } else {
        localStorage.setItem(STORAGE_KEY, next);
      }
    } catch {
      // Ignore storage access errors
    }
  }, []);

  useEffect(() => {
    syncMetaColorScheme(scheme);
  }, [scheme]);

  useEffect(() => {
    const handleStorage = (event: StorageEvent) => {
      if (event.key === STORAGE_KEY) {
        const next: ColorSchemePreference =
          event.newValue === "light" || event.newValue === "dark"
            ? event.newValue
            : "light dark";
        setSchemeState(next);
        syncMetaColorScheme(next);
      }
    };
    window.addEventListener("storage", handleStorage);
    return () => window.removeEventListener("storage", handleStorage);
  }, []);

  useEffect(() => {
    if (!window.matchMedia) return;
    const mq = window.matchMedia("(prefers-color-scheme: dark)");
    const onChange = (e: MediaQueryListEvent) => setSystemPrefersDark(e.matches);
    mq.addEventListener("change", onChange);
    return () => mq.removeEventListener("change", onChange);
  }, []);

  return {
    scheme,
    setScheme: updateScheme,
    systemPrefersDark
  };
}
