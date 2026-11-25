(ns heraldicon.heraldry.charge.other
  (:require
   [clojure.string :as str]
   [heraldicon.context :as c]
   [heraldicon.frontend.component.tree :as-alias tree]
   [heraldicon.frontend.js-event :as js-event]
   [heraldicon.frontend.library.arms.details :as-alias arms.details]
   [heraldicon.heraldry.charge.interface :as charge.interface]
   [heraldicon.heraldry.charge.other.colour :as other.colour]
   [heraldicon.heraldry.charge.other.defs :as other.defs]
   [heraldicon.heraldry.charge.shared :as charge.shared]
   [heraldicon.heraldry.charge.tincture-modifier :as tincture-modifier]
   [heraldicon.heraldry.render :as render]
   [heraldicon.heraldry.tincture :as tincture]
   [heraldicon.interface :as interface]
   [heraldicon.math.vector :as v]
   [heraldicon.render.ir :as ir]
   [heraldicon.render.outline :as outline]
   [heraldicon.render.padlock :as padlock]
   [heraldicon.svg.core :as svg]
   [heraldicon.svg.metadata :as svg.metadata]
   [heraldicon.svg.path :as path]
   [heraldicon.util.cache :as cache]
   [heraldicon.util.walk :as util.walk]
   [re-frame.core :as rf]))

(defmethod charge.interface/options :heraldry.charge.type/other [context]
  (-> (charge.shared/options context)
      (assoc :tincture {:eyed {:type :option.type/choice
                               :choices tincture/choices
                               :default :argent
                               :ui/label :string.charge.tincture-modifier/eyed}
                        :toothed {:type :option.type/choice
                                  :choices tincture/choices
                                  :default :argent
                                  :ui/label :string.charge.tincture-modifier/toothed}
                        :shadow {:type :option.type/range
                                 :min 0
                                 :max 1
                                 :default 1
                                 :ui/label :string.option/shadow
                                 :ui/step 0.01}
                        :highlight {:type :option.type/range
                                    :min 0
                                    :max 1
                                    :default 1
                                    :ui/label :string.option/highlight
                                    :ui/step 0.01}
                        :ui/label :string.entity/tinctures
                        :ui/element :ui.element/tincture-modifiers})
      (assoc :ignore-layer-separator?
             {:type :option.type/boolean
              :default (boolean (some #{:coat-of-arms} (:path context)))
              :ui/label :string.option/ignore-layer-separator?
              :ui/tooltip :string.tooltip/ignore-layer-separator?})))

(def ^:private centred-shape
  (cache/memoize
   ::centred-shape
   (fn centred-shape [shapes base-width base-height]
     (if (seq shapes)
       (mapv (fn [path]
               (-> path
                   first
                   path/parse-path
                   (path/translate (v/Vector. (- (/ base-width 2)) (- (/ base-height 2))))
                   path/to-svg))
             shapes)
       [["M" (- (/ base-width 2)) (- (/ base-height 2))
         "h" base-width
         "v" base-height
         "h" (- base-width)
         "z"]]))))

(derive :heraldry.charge.type/other :heraldry/charge)

(defmethod interface/properties :heraldry.charge.type/other [{:keys [load-charge-data] :as context}]
  (let [variant (interface/get-raw-data (c/++ context :variant))
        {charge-entity :entity
         entity-path :path
         :as charge-data} (when variant (load-charge-data variant))
        charge-entity (if (padlock/inaccessible? charge-data)
                        padlock/charge-entity
                        charge-entity)
        {:keys [width
                height
                data
                shapes]} (-> charge-entity :data :edn-data)
        base-width (js/parseFloat (or width "1"))
        base-height (js/parseFloat (or height "1"))
        base-shape (centred-shape shapes base-width base-height)
        unadjusted-charge (other.colour/clean-charge-data data)]
    (charge.shared/process-shape
     context
     {:base-shape base-shape
      :base-width base-width
      :base-height base-height
      :other? true
      :charge-entity charge-entity
      :charge-entity-path entity-path
      :unadjusted-charge unadjusted-charge})))

(defn- picked-replacements
  "The colours the tinctures of a charge resolve to, by placeholder kind. As
  data, they can key the memoized recolourings in other.colour, which a closure over the
  context couldn't."
  [tincture context]
  (into {}
        (keep (fn [[kind replacement]]
                (when (and (keyword? replacement)
                           (not= replacement :none))
                  [kind (tincture/pick replacement context)])))
        tincture))

(defn- shading? [kind placeholder-colours tincture]
  (let [qualifiers (case kind
                     :shadow tincture-modifier/shadow-qualifiers
                     :highlight tincture-modifier/highlight-qualifiers)]
    (and (some (fn [placeholder]
                 (or (= placeholder kind)
                     (and (vector? placeholder)
                          (-> placeholder second qualifiers))))
               (vals placeholder-colours))
         (kind tincture)
         (pos? (kind tincture)))))

;; a rect covering the charge in the field's frame, showing through the mask
(defn- masked-rect [mask-id reverse-transform attributes]
  [:g {:mask (str "url(#" mask-id ")")}
   [:rect (merge {:transform reverse-transform
                  :x -500
                  :y -500
                  :width 1100
                  :height 1100}
                 attributes)]])

(defn- add-mask [ir {:keys [id content]}]
  (ir/add-def ir [:mask {:id id} content]))

(defn- event-handlers [context {:keys [select-component-fn
                                       select-field-fn
                                       enter-component-fn
                                       leave-component-fn]}]
  {:on-click (when select-component-fn
               (js-event/handled
                #(select-component-fn context)))
   :on-double-click (when select-field-fn
                      (js-event/handled
                       #(select-field-fn context)))
   :on-mouse-enter (when enter-component-fn
                     (js-event/handled
                      #(enter-component-fn context)))
   :on-mouse-leave (when leave-component-fn
                     (js-event/handled
                      #(leave-component-fn context)))
   :style {:cursor "pointer"}})

;; the sanitizer drops event attributes from charge data, so the handlers go on
;; after it
(defn- with-fill-handlers [data select-fill-fn]
  (util.walk/postwalk (fn [element]
                        (if (and (vector? element)
                                 (not (map-entry? element))
                                 (-> element second map?)
                                 (-> element second :fill))
                          (let [attributes (second element)]
                            (-> element
                                (assoc-in [1 :on-click] (js-event/handled
                                                         #(select-fill-fn attributes)))
                                (assoc-in [1 :style :cursor] "pointer")))
                          element))
                      data))

(defn render-ir [context {:keys [anchor-point scale-x scale-y angle top-left unadjusted-charge
                                 charge-entity charge-entity-path]}]
  (let [{:keys [self-below-shield?
                render-pass-below-shield?
                ui-show-colours
                preview-original?
                charge-preview?
                select-fill-fn
                svg-export?
                clip?]
         :as render-hints} (c/render-hints context)
        charge-data (-> charge-entity :data :edn-data)
        charge-shapes (:shapes charge-data)
        base-width (js/parseFloat (-> charge-data :width (or "1")))
        base-height (js/parseFloat (-> charge-data :height (or "1")))
        placeholder-colours (-> charge-entity :data :colours)
        layer-separator-colours (other.colour/colours-for-modifier placeholder-colours :layer-separator)
        ignore-layer-separator? (interface/get-sanitized-data (c/++ context :ignore-layer-separator?))]
    (if (and charge-data
             ;; in order to require rendering, we either have
             ;; to be located in the right render pass
             ;; OR have some layer separator in the charge
             (or (= (boolean self-below-shield?)
                    (boolean render-pass-below-shield?))
                 (and (not ignore-layer-separator?)
                      (seq layer-separator-colours))))
      (let [highlight-colours? (and preview-original?
                                    (seq ui-show-colours))
            ui-show-colours (set ui-show-colours)
            ;; not all tinctures have their own options, but some do, so
            ;; override those with the sanitized values
            tincture (merge
                      (interface/get-raw-data (c/++ context :tincture))
                      (interface/get-sanitized-data (c/++ context :tincture)))
            outline-mode (if (or (interface/render-option :outline? context)
                                 (= (interface/render-option :mode context)
                                    :hatching)) :keep
                             (interface/get-sanitized-data (c/++ context :outline-mode)))
            fixed-tincture (-> charge-entity :data :fixed-tincture (or :none))
            render-field? (= fixed-tincture :none)
            landscape? (-> charge-entity :data :landscape?)
            render-shadow? (and (not preview-original?)
                                (shading? :shadow placeholder-colours tincture))
            render-highlight? (and (not preview-original?)
                                   (shading? :highlight placeholder-colours tincture))
            adjusted-charge (when-not preview-original?
                              (-> unadjusted-charge
                                  (other.colour/set-layer-separator-opacity
                                   layer-separator-colours
                                   (if highlight-colours?
                                     0.5
                                     1))
                                  (cond->
                                    (= outline-mode :remove) (other.colour/remove-outlines placeholder-colours)

                                    highlight-colours? (other.colour/replace-colours
                                                        (fn [colour]
                                                          (other.colour/highlight-colour
                                                           colour ui-show-colours))))))
            adjusted-charge-without-shading (when-not preview-original?
                                              (cond-> adjusted-charge
                                                (not highlight-colours?) (other.colour/remove-shading placeholder-colours)))
            fimbriation-shape (-> unadjusted-charge
                                  (other.colour/remove-shading placeholder-colours)
                                  (other.colour/remove-layer-separator placeholder-colours))
            hide-lower-layer? (and (seq layer-separator-colours)
                                   (not ignore-layer-separator?)
                                   (not render-pass-below-shield?))
            ;; on a flat-coloured field the charge can be painted directly instead of
            ;; showing the field through masks; clicks then select the charge, a
            ;; double click its field; a layer separator that hides lower layers
            ;; and transparent outlines need a mask to cut them away
            field-colour (when (and render-field?
                                    (not (or preview-original?
                                             landscape?
                                             highlight-colours?
                                             hide-lower-layer?
                                             (= outline-mode :transparent))))
                           (render/direct-fill-colour (c/++ context :field)))
            {mask :mask
             mask-inverted :mask-inverted
             mask-base :mask-base} (when-not (or preview-original?
                                                 landscape?
                                                 field-colour)
                                     (other.defs/masks adjusted-charge-without-shading
                                                       placeholder-colours
                                                       tincture
                                                       outline-mode
                                                       hide-lower-layer?))
            outline-colour (outline/color context)
            ;; furs and hatchings are drawn through masks in the field's frame;
            ;; below them their parts get the outline colour, like parts without
            ;; a replacement
            {pattern-picks true
             colour-picks false} (group-by (fn [[_kind fill]]
                                             (other.colour/url? fill))
                                           (picked-replacements tincture context))
            pattern-masks (when-not (or preview-original?
                                        landscape?
                                        highlight-colours?)
                            (mapv (fn [[fill kind-picks]]
                                    {:fill fill
                                     :mask (other.defs/pattern-mask adjusted-charge-without-shading
                                                                    placeholder-colours
                                                                    (into #{} (map first) kind-picks)
                                                                    hide-lower-layer?)})
                                  (group-by second pattern-picks)))
            picks (into (into {} colour-picks)
                        (map (fn [[kind _fill]]
                               [kind outline-colour]))
                        pattern-picks)
            ;; this is the one drawn on top of the masked field version, for the tincture replacements
            ;; and outline; the primary colour has no replacement here, which might make it shine through
            ;; around the edges, to prevent that, it is specifically replaced with black
            ;; the same is true for tincture codes for which no replacement has been set, as those should
            ;; become primary
            ;; so only render things that have a replacement or explicitly are set to "keep",
            ;; other things become black for the time being
            ;; TODO: perhaps they can be removed entirely? there still is a faint dark edge in some cases,
            ;; much less than before, however, and the dark edge is less obvious than the bright one
            adjusted-charge-without-shading (other.colour/set-layer-separator-opacity
                                             adjusted-charge-without-shading
                                             layer-separator-colours
                                             0)
            coloured-charge (when-not field-colour
                              (other.colour/colour-charge adjusted-charge-without-shading
                                                          placeholder-colours
                                                          picks
                                                          outline-colour))
            directly-coloured-charge (when field-colour
                                       (other.colour/colour-charge-directly adjusted-charge-without-shading
                                                                            placeholder-colours
                                                                            picks
                                                                            outline-colour
                                                                            outline-mode
                                                                            field-colour))
            layer-separator-colour-for-shadow-highlight (if hide-lower-layer?
                                                          "#000000"
                                                          "none")
            shadow-mask (when render-shadow?
                          (other.defs/shading-mask :shadow
                                                   adjusted-charge-without-shading
                                                   adjusted-charge
                                                   placeholder-colours
                                                   layer-separator-colour-for-shadow-highlight))
            highlight-mask (when render-highlight?
                             (other.defs/shading-mask :highlight
                                                      adjusted-charge-without-shading
                                                      adjusted-charge
                                                      placeholder-colours
                                                      layer-separator-colour-for-shadow-highlight))
            transform (str "translate(" (v/->str anchor-point) ")"
                           "rotate(" angle ")"
                           "scale(" scale-x "," scale-y ")"
                           "translate(" (v/->str top-left) ")")
            reverse-transform (str "translate(" (-> top-left (v/mul -1) v/->str) ")"
                                   "scale(" (/ 1 scale-x) "," (/ 1 scale-y) ")"
                                   "rotate(" (- angle) ")"
                                   "translate(" (-> anchor-point (v/mul -1) v/->str) ")")
            pattern-layers (into [:<>]
                                 (map (fn [{:keys [fill mask]}]
                                        (masked-rect (:id mask) reverse-transform {:fill fill})))
                                 pattern-masks)
            shading-layers [:<>
                            (when render-shadow?
                              (masked-rect (:id shadow-mask) reverse-transform
                                           {:fill "#001040"
                                            :style {:opacity (:shadow tincture)}}))
                            (when render-highlight?
                              (masked-rect (:id highlight-mask) reverse-transform
                                           {:fill "#ffffe8"
                                            :style {:opacity (:highlight tincture)}}))]
            charge-clip-path (when (or clip?
                                       (not (or svg-export?
                                                preview-original?)))
                               (other.defs/clip-path charge-shapes base-width base-height))]
        (-> (reduce (fn [ir {:keys [mask]}]
                      (add-mask ir mask))
                    ir/blank
                    pattern-masks)
            (cond->
              shadow-mask (-> (add-mask (:helper shadow-mask))
                              (add-mask shadow-mask))
              highlight-mask (-> (add-mask (:helper highlight-mask))
                                 (add-mask highlight-mask))
              mask (-> (add-mask mask)
                       (add-mask mask-inverted))
              (and mask
                   (= outline-mode :keep)) (add-mask mask-base)
              charge-clip-path (ir/add-def [:clipPath {:id (:id charge-clip-path)}
                                            (:content charge-clip-path)])
              (and render-field?
                   (not (or preview-original?
                            landscape?
                            highlight-colours?
                            field-colour))) (ir/add-child (c/++ context :field)))
            (assoc
             :body
             [:<>
              [:g (when-not (or svg-export?
                                charge-preview?)
                    (event-handlers context render-hints))
               [:g {:transform transform}
                [render/shape-fimbriation context
                 :fimbriation-shape fimbriation-shape
                 :reverse-transform reverse-transform
                 :scale (Math/abs (/ 1 scale-x))]
                [svg.metadata/attribution {:path charge-entity-path}]
                [:g (when charge-clip-path
                      {:clip-path (str "url(#" (:id charge-clip-path) ")")})
                 (cond
                   ;; the handlers report the charge's own ids, so they go on
                   ;; before the ids are made unique
                   preview-original? (cond-> unadjusted-charge
                                       select-fill-fn (with-fill-handlers select-fill-fn)
                                       true svg/make-unique-ids
                                       highlight-colours? (other.colour/replace-colours
                                                           (fn [colour]
                                                             (other.colour/highlight-colour
                                                              colour ui-show-colours))))
                   landscape? (svg/make-unique-ids unadjusted-charge)
                   highlight-colours? (svg/make-unique-ids adjusted-charge)
                   directly-coloured-charge [:<>
                                             (svg/make-unique-ids directly-coloured-charge)
                                             pattern-layers
                                             shading-layers]
                   :else [:<>
                          (when (= outline-mode :keep)
                            (masked-rect (:id mask-base) reverse-transform
                                         {:fill (outline/color context)}))

                          (when render-field?
                            [:g {:mask (str "url(#" (:id mask-inverted) ")")}
                             [:g {:transform reverse-transform}
                              [interface/ir-node (c/++ context :field)]]])

                          [:g {:mask (str "url(#" (:id mask) ")")}
                           (svg/make-unique-ids coloured-charge)]

                          pattern-layers
                          shading-layers])]]]

              (when (and (not svg-export?)
                         @(rf/subscribe [::tree/node-highlighted?
                                         ::arms.details/identifier
                                         (conj (:path context) :field)]))
                [:g {:transform transform}
                 (for [path charge-shapes]
                   ^{:key path}
                   [:path.node-highlighted {:d (str/join " " path)
                                            :style {:stroke-width (/ 1 scale-x)
                                                    :stroke-linecap "round"
                                                    :stroke-linejoin "round"
                                                    :fill "none"
                                                    :pointer-events "none"}}])])])))
      ir/blank)))
