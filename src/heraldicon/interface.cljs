(ns heraldicon.interface
  (:require
   [clojure.string :as str]
   [heraldicon.context :as c]
   [heraldicon.heraldry.component :as component]
   [heraldicon.heraldry.counterchange :as counterchange]
   [heraldicon.heraldry.field.environment :as environment]
   [heraldicon.heraldry.template :as template]
   [heraldicon.math.bounding-box :as bb]
   [heraldicon.options :as options]
   [heraldicon.render.ir :as ir]
   [heraldicon.render.options :as render.options]
   [heraldicon.svg.path :as path]
   [re-frame.core :as rf]
   [re-frame.db]
   [reagent.ratom]
   [taoensso.timbre :as log])
  (:require-macros
   [heraldicon.interface.macros :refer [defattribute]]
   [reagent.ratom :refer [reaction]]))

(def ^:dynamic *static-cache*
  "An atom while a server render runs, see the backend's with-render-state,
  nil in the browser. With it, the functions here compute their values
  directly, memoized for the render, instead of through re-frame
  subscriptions: a server render runs once and synchronously, so it needs no
  reactivity. The values are the same either way, only the caching differs."
  nil)

(def ^:private not-found (js-obj))

(defn static-value
  "The value of f for key, computed once per server render."
  [key f]
  (let [value (get @*static-cache* key not-found)]
    (if (identical? value not-found)
      (let [result (f)]
        (swap! *static-cache* assoc key result)
        result)
      value)))

(defn get-raw-data [{:keys [path]}]
  (if *static-cache*
    (get-in @re-frame.db/app-db path)
    @(rf/subscribe [:get path])))

(defn effective-component-type [context]
  (let [component-type (component/effective-type (get-raw-data (c/++ context :type)))]
    (if (some-> component-type namespace (= "heraldry.charge.type"))
      (let [data (get-raw-data (c/++ context :data))
            variant (get-raw-data (c/++ context :variant))]
        ;; TODO: this would fail if there's ever a charge-type for which no render method
        ;; exists and no variant is given
        (if (or data
                (seq variant)
                (= component-type :heraldry.charge.type/preview))
          :heraldry.charge.type/other
          component-type))
      component-type)))

(defmulti options effective-component-type)

(defmethod options :default [_context]
  nil)

(rf/reg-sub ::sanitized-data
  (fn [[_ {:keys [path]
           :as context}] _]
    [(rf/subscribe [:get path])
     (rf/subscribe [::options context])])

  (fn [[data options] [_ _context]]
    (options/sanitize-value-or-data data options)))

(declare get-options)

(defn get-sanitized-data [context]
  (let [context (c/scrub-render-hints context)]
    (if *static-cache*
      (static-value [::sanitized-data context]
                    #(options/sanitize-value-or-data (get-raw-data context) (get-options context)))
      @(rf/subscribe [::sanitized-data context]))))

(defn get-list-size [{:keys [path]
                      :as context}]
  (if *static-cache*
    (count (get-raw-data context))
    @(rf/subscribe [:get-list-size path])))

(defattribute get-options [context]
  (when (seq (:path context))
    (or (options context)
        (get (get-options (c/-- context)) (-> context :path last)))))

(defn- override-flag-default
  "The override's default for a flag option, if the override chooses the flag.
  The arms' own render options have no flag values unless their escutcheon is
  a flag as well."
  [key override-render-options-path]
  (when (and override-render-options-path
             (render.options/flag-keys key)
             (= (get-raw-data {:path (conj override-render-options-path :escutcheon)})
                :flag))
    (get-sanitized-data {:path (conj override-render-options-path key)})))

(defn render-option [key {:keys [render-options-path
                                 override-render-options-path] :as context}]
  (let [override-value (when override-render-options-path
                         (let [override-context {:path (conj override-render-options-path key)}
                               value (if (render.options/collection-owned key)
                                       (get-sanitized-data override-context)
                                       (get-raw-data override-context))]
                           ;; treat :none as nil
                           (when (not= value :none)
                             value)))]
    (if (some? override-value)
      override-value
      (if render-options-path
        (let [value (get-sanitized-data (c/<< context :path (conj render-options-path key)))]
          (if (some? value)
            value
            (override-flag-default key override-render-options-path)))
        (get (options/sanitize-value-or-data template/render-options (render.options/build nil)) key)))))

(defn- warn-not-implemented
  "Logs a missing method with what identifies the component; the whole
  context, with its component data and render hints, would flood the log."
  [fn-name context]
  (log/warn :not-implemented fn-name (effective-component-type context) (:path context)))

(defmulti render-component effective-component-type)

(defmethod render-component nil [context]
  (warn-not-implemented 'render-component context)
  [:<>])

;; Render results as data, see heraldicon.render.ir. A component type that
;; implements render-ir renders its children as ir-nodes and lists them in
;; :children; its render-component is render-ir-root, which emits the defs of
;; the whole subtree once. Types without render-ir are wrapped as they are.
(defmulti render-ir effective-component-type)

(defmethod render-ir :default [context]
  (assoc ir/blank :body [render-component context]))

(rf/reg-sub-raw ::render-ir
  (fn [_app-db [_ context]]
    (reaction (render-ir context))))

(defn get-render-ir [context]
  (if *static-cache*
    (static-value [::render-ir context] #(render-ir context))
    @(rf/subscribe [::render-ir context])))

(declare get-render-defs)

(defn- merge-render-defs [context]
  (let [{:keys [defs children]} (get-render-ir context)]
    (transduce (map get-render-defs) merge defs children)))

(rf/reg-sub-raw ::render-defs
  (fn [_app-db [_ context]]
    (reaction (merge-render-defs context))))

(defn get-render-defs
  "The defs of a node and all nodes below it."
  [context]
  (if *static-cache*
    (static-value [::render-defs context] #(merge-render-defs context))
    @(rf/subscribe [::render-defs context])))

(defn ir-node
  "Renders the body of a node; its defs are emitted by the nearest
  render-ir-root above it."
  [context]
  (:body (get-render-ir context)))

(defn render-ir-root [context]
  [:<>
   (ir/defs->hiccup (get-render-defs context))
   [ir-node context]])

(defmulti blazon-component effective-component-type)

(defmethod blazon-component nil [context]
  (warn-not-implemented 'blazon-component context)
  nil)

(defn blazon [context]
  (let [manual-blazon (get-sanitized-data (c/++ context :manual-blazon))]
    (if (str/blank? manual-blazon)
      (blazon-component context)
      (str "[" manual-blazon "]"))))

(declare parent)

(defn parent-node-context
  "The node that contains the component in the data tree. The position in the
  data decides it, not the component type:

  - a :field belongs to the component that owns it
  - an element of a list such as :components, :fields, :elements or :charges
    belongs to the owner of the list
  - a cottise belongs to the field of its ordinary

  Anything else, e.g. the coat of arms itself, has no parent."
  [{:keys [path]
    :as context}]
  (let [[container slot] (take-last 2 path)]
    (some-> (cond
              (= slot :coat-of-arms) nil
              (= slot :field) (c/-- context)
              (int? slot) (c/-- context 2)
              (= container :cottising) (parent (c/-- context 2))
              :else nil)
            c/remove-keys-for-children)))

(defn parent
  "The component whose geometry this one depends on. That's the node
  parent, except for charges in a charge group, which depend on the field the
  group sits in."
  [{:keys [path]
    :as context}]
  (let [node-parent (parent-node-context context)]
    (if (= (-> path drop-last last) :charges)
      (parent-node-context node-parent)
      node-parent)))

(defn- resolve-context [context]
  (if-let [path-redirect (c/get-key context :path-redirect)]
    ;; TODO: clean up old path's component data?
    (c/<< context :path path-redirect)
    context))

(defmulti properties effective-component-type)

(defmethod properties :default [context]
  (when context
    (warn-not-implemented 'properties context)))

(defattribute get-properties [context]
  (properties context))

(defmulti environment effective-component-type)

(defmethod environment :default [_context])

(defmulti subfield-environments effective-component-type)

(defmethod subfield-environments nil [_context])
(defmethod subfield-environments :default [context]
  (warn-not-implemented 'subfield-environments context))

(declare get-subfields-environment)

(defattribute get-subfield-environments [context]
  (let [context (resolve-context context)
        result (subfield-environments context)
        parent-bounding-box (:bounding-box (get-subfields-environment context))]
    (cond-> result
      (and parent-bounding-box
           (:subfields result))
      (update :subfields
              (fn [subfields]
                (mapv (fn [subfield-environment]
                        (environment/clamp-to-bounding-box subfield-environment parent-bounding-box))
                      subfields))))))

(defattribute get-environment [context]
  (environment (resolve-context context)))

(defattribute get-parent-environment [context]
  (or (c/get-key context :parent-environment-override)
      (get-environment (parent context))))

(defmulti render-shape effective-component-type)

(defmethod render-shape nil [context]
  (warn-not-implemented 'render-shape context))

(defmulti subfield-render-shapes effective-component-type)

(defmethod subfield-render-shapes nil [_context])
(defmethod subfield-render-shapes :default [context]
  (warn-not-implemented 'subfield-render-shapes context))

(defattribute get-subfield-render-shapes [context]
  (subfield-render-shapes (resolve-context context)))

(defattribute get-render-shape [context]
  (render-shape (resolve-context context)))

(defmulti exact-shape effective-component-type)

(declare get-exact-shape)

(defn get-exact-parent-shape [context]
  (or (c/get-key context :parent-shape)
      (get-exact-shape (parent context))))

(defn geometry-shape
  "The path(s) a render-shape exposes for geometric computation. Prefers the
  clean (non-squigglified) :clean-shape when a producer provides one, so that
  exact-shape and everything downstream of it (intersections, shrinking,
  couped/humetty, divisions) never run on the inflated squiggly display path.
  Falls back to :shape for producers that don't (yet) distinguish the two."
  [render-shape]
  (or (:clean-shape render-shape)
      (:shape render-shape)))

(defattribute get-exact-impacted-shape [context]
  (let [context (resolve-context context)
        shape (exact-shape context)
        components-context (c/++ context :components)
        num-components (get-list-size components-context)
        impactful-ordinary-contexts (into []
                                          (comp
                                           (map #(c/++ components-context %))
                                           (filter #(#{:heraldry.ordinary.type/chief
                                                       :heraldry.ordinary.type/base}
                                                     (get-raw-data (c/++ % :type)))))
                                          (range num-components))
        component-properties (map (fn [context]
                                    [context (get-properties context)])
                                  impactful-ordinary-contexts)
        chief-context (->> component-properties
                           (filter (comp #{:heraldry.ordinary.type/chief} :type second))
                           (sort-by (comp :y first :lower second) >)
                           first
                           first)
        chief-shape (some-> chief-context
                            get-render-shape
                            geometry-shape
                            first)
        base-context (->> component-properties
                          (filter (comp #{:heraldry.ordinary.type/base} :type second))
                          (sort-by (comp :y first :upper second) <)
                          first
                          first)
        base-shape (some-> base-context
                           get-render-shape
                           :shape
                           first)]
    (cond-> shape
      chief-shape (path/subtract-shape chief-shape)
      base-shape (path/subtract-shape base-shape))))

(declare get-parent-field-shape)

(defn fallback-exact-shape [context]
  (let [shape-path (geometry-shape (get-render-shape context))
        shape-path (if (vector? shape-path)
                     (first shape-path)
                     shape-path)]
    (path/intersect-shapes
     shape-path
     (get-parent-field-shape context))))

(defmethod exact-shape :default [context]
  (fallback-exact-shape context))

(defmethod exact-shape :heraldry/ordinary [context]
  (fallback-exact-shape context))

(defmethod exact-shape :heraldry/charge [context]
  ;; the charge dictates its own field, the parent field's shape does
  ;; not affect it like it does for ordinaries
  (-> (get-render-shape context) geometry-shape first))

(defattribute get-exact-shape [context]
  (exact-shape (resolve-context context)))

(defattribute get-field-edges [context]
  (:edges (subfield-render-shapes context)))

(defmulti bounding-box effective-component-type)

(defmethod bounding-box :default [context]
  (:bounding-box (get-environment context)))

(defattribute get-bounding-box [context]
  (bounding-box (resolve-context context)))

(defattribute get-impacted-environment [context]
  (let [{:keys [bounding-box
                root?]
         :as environment} (get-environment context)
        components-context (c/++ context :components)
        num-components (get-list-size components-context)
        impactful-ordinary-contexts (into []
                                          (comp
                                           (map #(c/++ components-context %))
                                           (filter #(#{:heraldry.ordinary.type/chief
                                                       :heraldry.ordinary.type/base}
                                                     (get-raw-data (c/++ % :type)))))
                                          (range num-components))
        component-properties (map get-properties impactful-ordinary-contexts)
        chief-impact (->> component-properties
                          (filter (comp #{:heraldry.ordinary.type/chief} :type))
                          (map (comp :y first :lower))
                          (apply max))
        base-impact (->> component-properties
                         (filter (comp #{:heraldry.ordinary.type/base} :type))
                         (map (comp :y first :upper))
                         (apply min))
        new-bounding-box (cond-> bounding-box
                           chief-impact (bb/shrink-top chief-impact :min-height 5)
                           base-impact (bb/shrink-bottom base-impact :min-height 5))]
    (if (= new-bounding-box bounding-box)
      environment
      (environment/create new-bounding-box nil :root? root?))))

(defmulti auto-ordinary-info (fn [ordinary-type _context]
                               ordinary-type))

(defattribute get-auto-ordinary-info [ordinary-type context]
  (auto-ordinary-info ordinary-type context))

(defmulti auto-arrangement (fn [ordinary-type _context]
                             ordinary-type))

(defmethod auto-arrangement :default [ordinary-type context]
  (log/warn :not-implemented 'auto-arrangement ordinary-type (:path context)))

(defattribute get-auto-arrangement [ordinary-type context]
  (auto-arrangement ordinary-type context))

;; The value an option left on auto actually takes, where the component
;; computes it instead of using the option's default, e.g. a charge's size
;; fitted to the space around it. Dispatches on the option's :ui/auto-value,
;; context is the option's; nil where the value can't be computed.
(defmulti auto-value (fn [auto-value-key _context]
                       auto-value-key))

(defmethod auto-value :default [_auto-value-key _context]
  nil)

(defattribute get-auto-value [auto-value-key context]
  (auto-value auto-value-key context))

(defmulti parent-field-environment effective-component-type)

(defmethod parent-field-environment :default [context]
  (let [parent-context (parent context)
        context-for-adapt-check (if (isa? (effective-component-type context) :heraldry/subfield)
                                  parent-context
                                  context)]
    (if (get-sanitized-data (c/++ context-for-adapt-check :adapt-to-ordinaries?))
      (get-impacted-environment parent-context)
      (get-environment parent-context))))

(defattribute get-parent-field-environment [context]
  (or (c/get-key context :parent-environment-override)
      (parent-field-environment context)))

(defmulti parent-field-shape effective-component-type)

(defmethod parent-field-shape :default [context]
  ;; top-level components other than the coat of arms, e.g. the ornaments, have no
  ;; parent; asking a nil context for its shape would recurse until the stack overflows
  (when-let [parent-context (parent context)]
    (let [context-for-adapt-check (if (isa? (effective-component-type context) :heraldry/subfield)
                                    parent-context
                                    context)]
      (if (get-sanitized-data (c/++ context-for-adapt-check :adapt-to-ordinaries?))
        (get-exact-impacted-shape parent-context)
        (get-exact-shape parent-context)))))

(defattribute get-parent-field-shape [context]
  (parent-field-shape context))

(defattribute get-subfields-environment [context]
  (if (get-sanitized-data (c/++ context :adapt-to-ordinaries?))
    (get-impacted-environment context)
    (get-environment context)))

(defattribute get-subfields-shape [context]
  (if (get-sanitized-data (c/++ context :adapt-to-ordinaries?))
    (get-exact-impacted-shape context)
    (get-exact-shape context)))

(declare counterchanged-tinctures)

;; keyed on the full context: the tincture mapping in the render hints matters
(defn- compute-counterchanged-tinctures [context]
  (if (= (get-sanitized-data (c/++ context :type))
         :heraldry.field.type/counterchanged)
    (-> (counterchanged-tinctures (parent (parent context)))
        reverse
        vec)
    (counterchange/get-tinctures (get-raw-data context) context)))

(rf/reg-sub-raw ::counterchanged-tinctures
  (fn [_app-db [_ context]]
    (reaction (compute-counterchanged-tinctures context))))

(defn counterchanged-tinctures [context]
  (if *static-cache*
    (static-value [::counterchanged-tinctures context] #(compute-counterchanged-tinctures context))
    @(rf/subscribe [::counterchanged-tinctures context])))
