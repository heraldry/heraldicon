(ns heraldicon.heraldry.charge.tincture-modifier
  (:require
   [goog.string :as gstring]
   [heraldicon.localization.string :as string]
   [heraldicon.options :as options]
   [heraldicon.util.colour :as colour]))

(def choices
  [[:string.charge.tincture-modifier.group/fauna
    [:string.charge.tincture-modifier/armed :armed]
    [:string.charge.tincture-modifier/attired :attired]
    [:string.charge.tincture-modifier/beaked :beaked]
    [:string.charge.tincture-modifier/bridled :bridled]
    [:string.charge.tincture-modifier/combed :combed]
    [:string.charge.tincture-modifier/disarmed :disarmed]
    [:string.charge.tincture-modifier/eyed :eyed]
    [:string.charge.tincture-modifier/eyed-peacock :eyed-peacock]
    [:string.charge.tincture-modifier/finned :finned]
    [:string.charge.tincture-modifier/hooded :hooded]
    [:string.charge.tincture-modifier/horned :horned]
    [:string.charge.tincture-modifier/incensed :incensed]
    [:string.charge.tincture-modifier/jessed :jessed]
    [:string.charge.tincture-modifier/langued :langued]
    [:string.charge.tincture-modifier/legged :legged]
    [:string.charge.tincture-modifier/maned :maned]
    [:string.charge.tincture-modifier/muzzled :muzzled]
    [:string.charge.tincture-modifier/orbed :orbed]
    [:string.charge.tincture-modifier/pizzled :pizzled]
    [:string.charge.tincture-modifier/ringed :ringed]
    [:string.charge.tincture-modifier/saddled :saddled]
    [:string.charge.tincture-modifier/scaled :scaled]
    [:string.charge.tincture-modifier/spurred :spurred]
    [:string.charge.tincture-modifier/tailed :tailed]
    [:string.charge.tincture-modifier/toothed :toothed]
    [:string.charge.tincture-modifier/tufted :tufted]
    [:string.charge.tincture-modifier/tusked :tusked]
    [:string.charge.tincture-modifier/unguled :unguled]
    [:string.charge.tincture-modifier/wattled :wattled]
    [:string.charge.tincture-modifier/winged :winged]]
   [:string.charge.tincture-modifier.group/flora
    [:string.charge.tincture-modifier/acorned :acorned]
    [:string.charge.tincture-modifier/barbed :barbed]
    [:string.charge.tincture-modifier/bladed :bladed]
    [:string.charge.tincture-modifier/eradicated :eradicated]
    [:string.charge.tincture-modifier/flowered :flowered]
    [:string.charge.tincture-modifier/fructed :fructed]
    [:string.charge.tincture-modifier/leaved :leaved]
    [:string.charge.tincture-modifier/seeded :seeded]
    [:string.charge.tincture-modifier/slipped :slipped]
    [:string.charge.tincture-modifier/veined :veined]]
   [:string.charge.tincture-modifier.group/helmet
    [:string.charge.tincture-modifier/barred :barred]
    [:string.charge.tincture-modifier/lined :lined]
    [:string.charge.tincture-modifier/trimmed :trimmed]]
   [:string.charge.tincture-modifier.group/edifice
    [:string.charge.tincture-modifier/flagged :flagged]
    [:string.charge.tincture-modifier/masoned :masoned]
    [:string.charge.tincture-modifier/portcullised :portcullised]
    [:string.charge.tincture-modifier/ported :ported]
    [:string.charge.tincture-modifier/roofed :roofed]
    [:string.charge.tincture-modifier/towered :towered]
    [:string.charge.tincture-modifier/windowed :windowed]]
   [:string.charge.tincture-modifier.group/person
    [:string.charge.tincture-modifier/armoured :armoured]
    [:string.charge.tincture-modifier/bearded :bearded]
    [:string.charge.tincture-modifier/belted :belted]
    [:string.charge.tincture-modifier/buckled :buckled]
    [:string.charge.tincture-modifier/clasped :clasped]
    [:string.charge.tincture-modifier/crined :crined]
    [:string.charge.tincture-modifier/gauntleted :gauntleted]
    [:string.charge.tincture-modifier/gloved :gloved]
    [:string.charge.tincture-modifier/habited :habited]
    [:string.charge.tincture-modifier/vested :vested]]
   [:string.charge.tincture-modifier.group/other
    [:string.charge.tincture-modifier/cabled :cabled]
    [:string.charge.tincture-modifier/caparisoned :caparisoned]
    [:string.charge.tincture-modifier/chained :chained]
    [:string.charge.tincture-modifier/collared :collared]
    [:string.charge.tincture-modifier/crowned :crowned]
    [:string.charge.tincture-modifier/enflamed :enflamed]
    [:string.charge.tincture-modifier/erased :erased]
    [:string.charge.tincture-modifier/feathered :feathered]
    [:string.charge.tincture-modifier/garnished :garnished]
    [:string.charge.tincture-modifier/gemmed :gemmed]
    [:string.charge.tincture-modifier/glazed :glazed]
    [:string.charge.tincture-modifier/handled :handled]
    [:string.charge.tincture-modifier/hilted :hilted]
    [:string.charge.tincture-modifier/illuminated :illuminated]
    [:string.charge.tincture-modifier/imbrued :imbrued]
    [:string.charge.tincture-modifier/irradiated :irradiated]
    [:string.charge.tincture-modifier/marked :marked]
    [:string.charge.tincture-modifier/nimbed :nimbed]
    [:string.charge.tincture-modifier/pennoned :pennoned]
    [:string.charge.tincture-modifier/pommeled :pommeled]
    [:string.charge.tincture-modifier/rigged :rigged]
    [:string.charge.tincture-modifier/sealed :sealed]
    [:string.charge.tincture-modifier/shafted :shafted]
    [:string.charge.tincture-modifier/stringed :stringed]
    [:string.charge.tincture-modifier/tasselled :tasselled]
    [:string.charge.tincture-modifier/tipped :tipped]
    [:string.charge.tincture-modifier/turned-up :turned-up]
    [:string.charge.tincture-modifier/wreathed :wreathed]]])

(def modifier-map
  (options/choices->map choices))

(def for-charge-choices
  (vec (concat [[:string.charge.tincture-modifier.group/technical
                 [:string.charge.tincture-modifier.special/keep :keep]
                 [:string.charge.tincture-modifier.special/primary :primary]
                 [:string.charge.tincture-modifier.special/secondary :secondary]
                 [:string.charge.tincture-modifier.special/tertiary :tertiary]
                 [:string.charge.tincture-modifier.special/outline :outline]
                 [:string.charge.tincture-modifier.special/shadow :shadow]
                 [:string.charge.tincture-modifier.special/highlight :highlight]
                 [:string.charge.tincture-modifier.special/layer-separator :layer-separator]]]
               choices)))

(def for-charge-map
  (options/choices->map for-charge-choices))

(def applicable-map
  (dissoc for-charge-map
          :keep :primary :outline :layer-separator))

(defn modifier [value]
  (if (vector? value)
    (first value)
    value))

(defn qualifier [value]
  (if (vector? value)
    (let [qualifier (second value)]
      (if (= qualifier :reference)
        :none
        qualifier))
    :none))

(defn parse-colour-value-and-qualifier [current]
  (if (vector? current)
    current
    [current nil]))

(defn make-qualifier-keyword [kind percentage]
  (let [keyword-suffix (gstring/format "%02d" percentage)]
    (keyword (str (name kind) "-" keyword-suffix))))

(defn- make-qualifier [kind percentage]
  (let [qualifier-name (str percentage "%")
        colour (colour/percent-grey percentage)]
    {:key (make-qualifier-keyword kind percentage)
     :name (string/str-tr qualifier-name " " (if (= kind :shadow)
                                               :string.option/shadow
                                               :string.option/highlight))
     :colour colour}))

(def ^:private qualifier-percentages
  (range 5 100 5))

(def shadow-qualifiers
  (into {}
        (map (fn [percentage]
               (let [{:keys [key colour]} (make-qualifier :shadow percentage)]
                 [key colour])))
        qualifier-percentages))

(def highlight-qualifiers
  (into {}
        (map (fn [percentage]
               (let [{:keys [key colour]} (make-qualifier :highlight percentage)]
                 [key colour])))
        qualifier-percentages))

(def qualifier-choices
  (vec (concat (->> qualifier-percentages
                    reverse
                    (map (fn [percentage]
                           (let [{:keys [name key]} (make-qualifier :highlight percentage)]
                             [name key]))))
               [[:string.charge.tincture-modifier/none :none]]
               [[:string.charge.tincture-modifier.shading/reference :reference]]
               (map (fn [percentage]
                      (let [{:keys [name key]} (make-qualifier :shadow percentage)]
                        [name key]))
                    qualifier-percentages))))

(def qualifier-for-charge-map
  (options/choices->map qualifier-choices))
