(ns heraldicon.export.ribbon
  (:require
   [heraldicon.context :as c]
   [heraldicon.export.core :as export]
   [heraldicon.render.ribbon :as render.ribbon]
   [heraldicon.util.uid :as uid]))

(defn- prepare-context
  "Stores the ribbon entity in the bound app-db and returns the context of the
  ribbon."
  [entity-data]
  (let [unique-path (export/unique-path entity-data)]
    (export/set-data! unique-path entity-data)
    {:path (conj unique-path :data :ribbon)}))

(defn used-fonts
  "The fonts render-svg embeds. Call it inside export/with-render-state."
  [entity-data]
  (render.ribbon/used-fonts (prepare-context entity-data)))

(defn render-svg
  "Renders a ribbon synchronously. Call it inside export/with-render-state.
  font-data-uris maps a font to its data URI."
  [entity-data & {:keys [font-data-uris]}]
  (uid/reset)
  (-> (prepare-context entity-data)
      (c/set-render-hint :svg-export? true
                         :embed-fonts (partial export/embed-fonts font-data-uris))
      render.ribbon/render-standalone
      export/svg-markup))
