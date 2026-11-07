(ns heraldicon.frontend.storage-migration
  (:require
   [taoensso.timbre :as log]))

;; TODO: remove a few months after 2026-11-07, once returning visitors have migrated
(def ^:private renamed-keys
  {"cl-session-id" "heraldicon/session-id"
   "cl-user-id" "heraldicon/user-id"
   "cl-username" "heraldicon/username"
   "cl-dark-mode" "heraldicon/dark-mode"
   "cl-height-limit-mode" "heraldicon/height-limit-mode"
   "cl-png-export-width" "heraldicon/png-export-width"
   "hd-language" "heraldicon/language"})

(defn migrate-legacy-keys! []
  (try
    (let [storage js/localStorage]
      (doseq [[old-key new-key] renamed-keys]
        (when-some [value (.getItem storage old-key)]
          (when (nil? (.getItem storage new-key))
            (.setItem storage new-key value))
          (.removeItem storage old-key))))
    (catch :default e
      (log/warn e "Local storage key migration failed"))))
