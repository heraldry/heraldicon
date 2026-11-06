(ns heraldicon.frontend.component.private-assets
  (:require
   [heraldicon.entity.attribution :as attribution]
   [heraldicon.frontend.component.tree :as tree]
   [heraldicon.frontend.js-event :as js-event]
   [heraldicon.frontend.language :refer [tr]]
   [heraldicon.localization.string :as string]
   [re-frame.core :as rf]))

(defn- type-key [entity-type]
  (case entity-type
    :heraldicon.entity.type/arms :string.entity/arms
    :heraldicon.entity.type/charge :string.entity/charge
    :heraldicon.entity.type/ribbon :string.entity/ribbon))

(defn- reference-matches? [{:keys [id version]} reference]
  (and (= (:id reference) id)
       (= (or (:version reference) 0) version)))

(defn- usage? [{:keys [type] :as asset} node]
  (case type
    :heraldicon.entity.type/charge (and (some-> node :type namespace (= "heraldry.charge.type"))
                                        (reference-matches? asset (:variant node)))
    :heraldicon.entity.type/ribbon (and (some-> node :type (isa? :heraldry/motto))
                                        (reference-matches? asset (:ribbon-variant node)))
    :heraldicon.entity.type/arms (reference-matches? asset (:reference node))))

(defn- usage-paths [data path pred]
  (cond
    (map? data) (into (if (pred data) [path] [])
                      (mapcat (fn [[k v]]
                                (usage-paths v (conj path k) pred)))
                      data)
    (vector? data) (into []
                         (comp (map-indexed (fn [idx v]
                                              (usage-paths v (conj path idx) pred)))
                               cat)
                         data)
    :else []))

(defn- select-link [identifier path content]
  [:a {:href "#"
       :on-click (js-event/handled #(rf/dispatch [::tree/select-node identifier path]))}
   content])

(defn- entry [form-db-path identifier {:keys [id version name] :as asset}]
  (let [paths (sort (usage-paths @(rf/subscribe [:get form-db-path]) form-db-path (partial usage? asset)))]
    ^{:key [id version]}
    [:li
     [tr (type-key (:type asset))]
     ": "
     (if (seq paths)
       [select-link identifier (first paths) name]
       ;; a new tab keeps the unsaved changes of the current form
       [:a {:href (attribution/full-url-for-entity-data asset)
            :target "_blank"
            :rel "noopener"}
        name])
     (when (pos? version)
       (str " (" (string/format-tr (tr :string.user.message/private-asset-version) version) ")"))
     (into [:<>]
           (map-indexed (fn [idx path]
                          ^{:key idx}
                          [:<> " " [select-link identifier path (str "#" (+ idx 2))]]))
           (rest paths))]))

(defn error-details [form-db-path identifier {:keys [private-assets other-private-count]}]
  [:<>
   (when (seq private-assets)
     (into [:ul]
           (map (partial entry form-db-path identifier))
           private-assets))
   (when (pos? (or other-private-count 0))
     [:p (string/format-tr (tr :string.user.message/private-assets-of-other-users)
                           other-private-count)])])
