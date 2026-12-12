(ns heraldicon.frontend.element.charge-variant-select
  (:require
   [heraldicon.context :as c]
   [heraldicon.entity.id :as id]
   [heraldicon.frontend.element.charge-select :as charge-select]
   [heraldicon.frontend.element.core :as element]
   [heraldicon.frontend.element.submenu :as submenu]
   [heraldicon.frontend.entity.preview :as preview]
   [heraldicon.frontend.js-event :as js-event]
   [heraldicon.frontend.language :refer [tr]]
   [heraldicon.frontend.macros :as macros]
   [heraldicon.frontend.repository.entity :as repository.entity]
   [heraldicon.frontend.tooltip :as tooltip]
   [heraldicon.heraldry.charge.options :as charge.options]
   [heraldicon.interface :as interface]
   [re-frame.core :as rf]
   [reitit.frontend.easy :as reife]))

(macros/reg-event-db ::update
  (fn [db [_ path changes]]
    (update-in db path merge changes)))

(defn- charge-type-choice [path key display-name & {:keys [selected?]}]
  (let [choice [:img.clickable {:style {:width "4em"
                                        :height "4.5em"}
                                :on-click (js-event/handled
                                           #(rf/dispatch [::update path {:type key
                                                                         :attitude nil
                                                                         :facing nil
                                                                         :data nil
                                                                         :variant nil}]))
                                :src (str "/svg/charge-type-" (name key) "-" (if selected? "selected" "unselected") ".svg")}]]
    [tooltip/choice display-name choice]))

(defn choice-preview-url [context]
  (if (interface/get-raw-data (c/++ context :preview?))
    "/svg/charge-type-roundel-unselected.svg"
    (let [charge-type-context (c/++ context :type)
          variant-context (c/++ context :variant)
          {:keys [inherited default]} (interface/get-options charge-type-context)
          current-value (interface/get-raw-data charge-type-context)
          value (or current-value
                    inherited
                    default)
          variant (interface/get-raw-data variant-context)]
      (if variant
        (preview/url
         :charge variant
         :width 100
         :height 120)
        (str "/svg/charge-type-" (name value) "-unselected.svg")))))

(defn- variant-changes [{:keys [id version data]}]
  (merge {:type :heraldry.charge.type/other
          :variant {:id id
                    :version version}
          :attitude nil
          :facing nil}
         (select-keys data [:attitude :facing])))

(defn- newer-version
  "The latest version of the charge, if the context uses an older one."
  [context]
  (let [{:keys [id version]} (interface/get-raw-data (c/++ context :variant))]
    (when (string? id)
      @(rf/subscribe [::repository.entity/newer-version id version]))))

(defn- upgrade-handler [context charge]
  (js-event/handled #(rf/dispatch [::update (:path context) (variant-changes charge)])))

(defn upgrade-indicator
  "Marks a charge that has a newer version. With :upgrade? true a click upgrades the charge."
  [context & {:keys [upgrade?]}]
  (when-let [charge (newer-version context)]
    [:i.fas.fa-angle-double-up.charge-upgrade-indicator
     (if upgrade?
       {:class "clickable"
        :title (tr :string.banner/newer-charge-version-click)
        :on-click (upgrade-handler context charge)}
       {:title (tr :string.banner/newer-charge-version)})]))

(defn- upgrade-banner [context]
  (when-let [charge (newer-version context)]
    [:div.banner.success {:style {:margin-bottom "10px"}}
     [:i.fas.fa-angle-double-up]
     ;; the span keeps the text inline, flex would drop the whitespace before the link
     [:span
      [tr :string.banner/newer-charge-version]
      " "
      [:a {:href "#"
           :on-click (upgrade-handler context charge)}
       [tr :string.banner/upgrade-charge-version]]]]))

(defn- choice-preview [context]
  (let [variant-context (c/++ context :variant)
        variant (interface/get-raw-data variant-context)
        img-url (choice-preview-url context)]
    [:div {:style {:transform (when (not variant)
                                "translate(-0.333em,0)")
                   :position "relative"
                   :width "4em"
                   :height "4.5em"
                   :border (when variant
                             "1.5px solid #ddd")}}
     [:img.clickable {:src img-url
                      :style {:position "absolute"
                              :margin "auto"
                              :top 0
                              :left 0
                              :right 0
                              :bottom 0
                              :max-width "100%"
                              :max-height "100%"}}]
     [upgrade-indicator context :upgrade? true]]))

(defmethod element/element :ui.element/charge-variant-select [context]
  (when-let [option (interface/get-options context)]
    (let [charge-context (c/-- context)
          variant-context (c/++ charge-context :variant)
          variant (interface/get-raw-data variant-context)
          current-value (interface/get-raw-data context)
          {:keys [inherited default choices]
           :ui/keys [label]} option
          value (or current-value
                    inherited
                    default)]
      [:div.ui-setting
       (when label
         [:label [tr label]])
       [:div.option
        [submenu/submenu context :string.option/select-charge
         [:div
          [tr (charge.options/title charge-context)]
          [choice-preview charge-context]]
         {:style {:position "fixed"
                  :left "45vw"
                  :width "53vw"
                  :top "10vh"
                  :height "80vh"}}
         [:div
          [upgrade-banner charge-context]
          (into [:<>]
                (map (fn [[display-name key]]
                       ^{:key key}
                       [charge-type-choice (:path charge-context) key display-name :selected? (and (= key value)
                                                                                                   (not variant))]))
                choices)
          [charge-select/list-charges
           (fn [{:keys [id] :as charge}]
             {:href (reife/href :route.charge.details/by-id {:id (id/for-url id)})
              :on-click (fn [event]
                          (doto event
                            .preventDefault
                            .stopPropagation)
                          (rf/dispatch [::update (:path charge-context) (variant-changes charge)]))})
           {:selected-item variant
            :favour-heraldicon? true
            :initial-sorting-mode :favorites
            :display-selected-item? true
            :default-list-mode :small
            :list-id :charge-variant-select}]]]]])))
