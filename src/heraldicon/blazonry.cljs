(ns heraldicon.blazonry
  (:require
   [clojure.string :as str]
   [heraldicon.localization.string :as string]))

;; TODO: this could become a multi method based on a keyword hierarchy,
;; heraldry.tincture/term would then be a defmethod for a
;; tincture keyword, etc.
(defn term [keyword]
  (when keyword
    (-> keyword
        name
        (str/replace "-" " ")
        (str/replace "fleur de lis" "fleur-de-lis")
        (str/replace "fleur de lys" "fleur-de-lys"))))

(defn line-term [{:keys [type]}]
  (when (not= type :straight)
    (term type)))

(defn term-cap-first [keyword]
  (-> keyword
      term
      string/upper-case-first))
