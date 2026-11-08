(ns heraldicon.frontend.library.charge.details
  (:require
   [cljs.core.async :refer [go]]
   [clojure.walk :as walk]
   [com.wsscode.async.async-cljs :refer [<?]]
   [heraldicon.context :as c]
   [heraldicon.frontend.attribution :as attribution]
   [heraldicon.frontend.component.dependents :as dependents]
   [heraldicon.frontend.component.form :as form]
   [heraldicon.frontend.component.tree :as tree]
   [heraldicon.frontend.context :as context]
   [heraldicon.frontend.element.charge-type-select :as-alias charge-type-select]
   [heraldicon.frontend.entity.buttons :as buttons]
   [heraldicon.frontend.entity.core :as entity]
   [heraldicon.frontend.entity.details :as details]
   [heraldicon.frontend.entity.form :as entity.form]
   [heraldicon.frontend.history.core :as history]
   [heraldicon.frontend.language :refer [tr]]
   [heraldicon.frontend.layout :as layout]
   [heraldicon.frontend.library.charge.list :as library.charge.list]
   [heraldicon.frontend.library.charge.processing :as processing]
   [heraldicon.frontend.library.charge.shared :refer [entity-type]]
   [heraldicon.frontend.macros :as macros]
   [heraldicon.frontend.message :as message]
   [heraldicon.frontend.modal :as modal]
   [heraldicon.frontend.repository.charge-types :as repository.charge-types]
   [heraldicon.frontend.title :as title]
   [heraldicon.frontend.user.session :as session]
   [heraldicon.heraldry.template :as template]
   [heraldicon.interface :as interface]
   [heraldicon.math.bounding-box :as bb]
   [heraldicon.util.colour :as colour]
   [re-frame.core :as rf]
   [taoensso.timbre :as log]))

(def ^:private preview-db-path
  [:ui :charge-preview])

(def ^:private original-preview-db-path
  [:ui :charge-original])

(macros/reg-event-fx ::set-svg-data
  (fn [{:keys [db]} [_ db-path prepared-edn-data raw-svg-data bounding-box shapes]]
    (let [width (bb/width bounding-box)
          height (bb/height bounding-box)
          existing-colours (get-in db (conj db-path :colours))]
      (modal/stop-loading)
      {:db (update-in db db-path merge
                      (processing/update-colours-map
                       {:colours existing-colours
                        :edn-data {:data prepared-edn-data
                                   :width width
                                   :height height
                                   :shapes shapes}
                        :svg-data raw-svg-data}))
       :dispatch [::clear-selected-colours]})))

(rf/reg-fx ::process-svg-file
  (fn [[db-path raw-svg-data colours current-data]]
    (go
      (try
        (let [{:keys [data bounding-box shapes]} (<? (processing/process-svg raw-svg-data colours
                                                                             :current-data current-data))]
          (rf/dispatch [::set-svg-data db-path data raw-svg-data bounding-box shapes]))
        (catch :default e
          (modal/stop-loading)
          (log/error e "load svg file error"))))))

(rf/reg-event-fx ::reprocess-svg-file
  (fn [{:keys [db]} [_ db-path]]
    (modal/start-loading)
    {::process-svg-file [db-path
                         (get-in db (conj db-path :svg-data))
                         (get-in db (conj db-path :colours))
                         (get-in db (conj db-path :edn-data :data))]}))

(rf/reg-fx ::measure-charge-data
  (fn [[db-path raw-svg-data colours current-data]]
    (go
      (try
        (let [{:keys [data bounding-box shapes]} (<? (processing/measure-charge-data raw-svg-data colours current-data))]
          (rf/dispatch [::set-svg-data db-path data raw-svg-data bounding-box shapes]))
        (catch :default e
          (modal/stop-loading)
          (log/error e "measure charge error"))))))

(rf/reg-event-fx ::measure-charge-data
  (fn [{:keys [db]} [_ db-path]]
    (modal/start-loading)
    {::measure-charge-data [db-path
                            (get-in db (conj db-path :svg-data))
                            (get-in db (conj db-path :colours))
                            (get-in db (conj db-path :edn-data :data))]}))

(macros/reg-event-fx ::load-svg-file
  (fn [{:keys [db]} [_ db-path data]]
    {::process-svg-file [db-path data (get-in db (conj db-path :colours))]}))

(def show-colours-path
  [:ui :colours :show])

(macros/reg-event-db ::toggle-select-colour
  (fn [db [_ colour]]
    (cond-> db
      (not= colour "none") (update-in (conj show-colours-path (colour/normalize colour)) not))))

(macros/reg-event-db ::clear-selected-colours
  (fn [db _]
    (assoc-in db show-colours-path nil)))

(rf/reg-sub ::selected-colours
  (fn [_ _]
    (rf/subscribe [:get show-colours-path]))

  (fn [colours _]
    (set (keep (fn [[k v]]
                 (when v
                   k))
               colours))))

(defn- generate-new-colour [colours]
  (loop [new-colour (colour/random)]
    (if (contains? colours new-colour)
      (recur (colour/random))
      new-colour)))

(defn- colourize-element [element-id colour data]
  (if element-id
    (walk/postwalk (fn [element]
                     (if (and (vector? element)
                              (-> element second map?)
                              (-> element second :id (= element-id)))
                       (assoc-in element [1 :fill] colour)
                       element))
                   data)
    data))

(macros/reg-event-db ::colourize-element
  (fn [db [_ form-db-path element-id]]
    (let [colours (set (keys (get-in db (conj form-db-path :data :colours))))
          new-colour (generate-new-colour colours)]
      (-> db
          (update-in (conj form-db-path :data :edn-data :data) (partial colourize-element element-id new-colour))
          (update-in (conj form-db-path :data) processing/update-colours-map)))))

(defn- svg-fill-clicked [form-db-path element event]
  (doto event
    .preventDefault
    .stopPropagation)
  (if @(rf/subscribe [::colourize-mode?])
    (rf/dispatch [::colourize-element form-db-path (-> element second :id)])
    (rf/dispatch [::toggle-select-colour (-> element second :fill)])))

(def ^:private colourize-mode-path
  [:ui :charge-edit :colourize-mode?])

(rf/reg-sub ::colourize-mode?
  (fn [_ _]
    (rf/subscribe [:get colourize-mode-path]))

  (fn [value _]
    value))

(macros/reg-event-db ::toggle-colourize-mode
  (fn [db _]
    (update-in db colourize-mode-path not)))

(defn- edit-controls []
  (let [colourize-mode? @(rf/subscribe [::colourize-mode?])]
    [:div.no-select {:style {:position "absolute"
                             :left "20px"
                             :top "20px"}}
     [:button {:on-click #(rf/dispatch [::toggle-colourize-mode])
               :style (when colourize-mode?
                        {:color "#ffffff"
                         :background-color "#ff8020"})}
      [tr :string.button/colourize]]
     " "
     (when colourize-mode?
       [tr :string.charge.editor/colourize-info])]))

(defn- prepare-for-preview [data form-db-path]
  (update-in data
             [:edn-data :data]
             (fn [charge-data]
               (walk/postwalk (fn [element]
                                (if (and (vector? element)
                                         (-> element second map?)
                                         (-> element second :fill))
                                  (-> element
                                      (assoc-in [1 :on-click] (partial svg-fill-clicked form-db-path element))
                                      (assoc-in [1 :style :cursor] "pointer"))
                                  element))
                              charge-data))))

(rf/reg-sub ::original-charge-data
  (fn [_ _]
    (rf/subscribe [:get (conj (entity.form/data-path :heraldicon.entity.type/charge) :data)]))

  (fn [data _]
    {:data (prepare-for-preview data (entity.form/data-path :heraldicon.entity.type/charge))}))

(defn- preview [& {:keys [original?]}]
  (let [base-path (if original?
                    original-preview-db-path
                    preview-db-path)
        context (-> context/default
                    (c/<< :path (conj base-path :coat-of-arms))
                    (c/<< :render-options-path (conj base-path :render-options))
                    (c/set-render-hint :ui-show-colours @(rf/subscribe [::selected-colours])
                                       :charge-preview? true
                                       :preview-original? original?))
        bounding-box (interface/get-bounding-box context)]
    [:svg {:viewBox (-> bounding-box
                        (bb/scale 5)
                        (bb/->viewbox :margin 10))
           :preserveAspectRatio "xMidYMid meet"
           :style {:width "100%"}
           :data-tour "charge-original-preview"}
     [:g {:transform "scale(5,5)"}
      [interface/render-component context]]]))

(defn- upload-file [form-db-path event]
  (modal/start-loading-sync)
  (let [file (-> event .-target .-files (.item 0))]
    (when file
      (let [reader (js/FileReader.)]
        (set! (.-onloadend reader) (fn []
                                     (let [raw-data (.-result reader)]
                                       (rf/dispatch [::load-svg-file (conj form-db-path :data) raw-data]))))
        (set! (-> event .-target .-value) "")
        (.readAsText reader file)))))

(defn- svg-buttons [form-db-path]
  (let [charge-svg-url @(rf/subscribe [:get (conj form-db-path :data :svg-data-url)])
        can-upload? (and @(rf/subscribe [::session/logged-in?])
                         (or (not @(rf/subscribe [::entity/saved? form-db-path]))
                             @(rf/subscribe [::entity/owned-by? form-db-path @(rf/subscribe [::session/data])])
                             @(rf/subscribe [::session/admin?])))]
    [:<>
     [:label.button {:data-tour "charge-upload"
                     :for "upload"
                     :class (when-not can-upload?
                              "disabled")
                     :style {:display "inline-block"
                             :width "auto"
                             :flex "initial"
                             :margin-right "10px"}}
      [tr :string.button/upload-svg]
      [:input {:type "file"
               :accept "image/svg+xml"
               :id "upload"
               :disabled (not can-upload?)
               :on-change (when can-upload?
                            (partial upload-file form-db-path))
               :style {:display "none"}}]]
     (when charge-svg-url
       [:a {:href charge-svg-url
            :target "_blank"
            :style {:flex "initial"
                    :padding-top "0.5em"
                    :white-space "nowrap"}}
        [tr :string.miscellaneous/svg-file]])]))

(defn- charge-form [form-db-path]
  (rf/dispatch [::title/set-from-path-or-default
                (conj form-db-path :name)
                :string.text.title/create-charge])
  (rf/dispatch-sync [::tree/node-select-default
                     ::identifier
                     form-db-path [form-db-path
                                   preview-db-path]])
  (layout/three-columns
   [:<>
    [preview :original? true]
    [edit-controls]]
   [:<>
    ;; the preview's charges compute their auto size, which needs load-charge-data and
    ;; the preview's escutcheon
    [form/active (-> context/default
                     (c/<< :render-options-path (conj preview-db-path :render-options))
                     (c/<< ::tree/identifier ::identifier))]
    [message/display entity-type]
    [buttons/buttons entity-type
     [svg-buttons form-db-path]]
    [attribution/attribution {:path form-db-path}]
    [dependents/used-by form-db-path]
    [attribution/for-dates {:path form-db-path}]]
   [:<>
    [history/buttons form-db-path]
    [tree/tree
     ::identifier
     [form-db-path
      :spacer
      (conj preview-db-path :render-options)
      :spacer
      (conj preview-db-path :coat-of-arms :field :components 0)]]
    [:div {:data-tour "charge-preview"}
     [preview]]]
   :banner (let [entity-id @(rf/subscribe [:get (conj form-db-path :id)])
                 entity-version @(rf/subscribe [:get (conj form-db-path :version)])]
             [details/latest-version-banner
              entity-id
              entity-version
              (library.charge.list/on-select {:id entity-id})])))

(defn create-view []
  [details/create-view entity-type charge-form #(go template/charge-entity)])

(def ^:private entity-id-cache-path
  [:ui :charge-edit :entity-id])

(rf/reg-event-db
  ::clear-charge-type-data
  (fn [db [_ id version]]
    (-> db
        (assoc-in entity-id-cache-path [id version])
        (repository.charge-types/clear)
        (tree/clear ::charge-type-select/identifier))))

(defn details-view [{{{:keys [id version]} :path} :parameters}]
  ;; this makes sure to clear the charge-type select field's state and the charge-types data in
  ;; the repository, because the loaded charge might have a new charge-type that doesn't exist in
  ;; the cached data; it's not an ideal mechanism
  (when (not= [id version] @(rf/subscribe [:get entity-id-cache-path]))
    (rf/dispatch-sync [::clear-charge-type-data id version]))
  [details/by-id-view (str "charge:" id) version charge-form])
