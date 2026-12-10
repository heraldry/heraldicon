(ns heraldicon.frontend.entity.action.moderation
  (:require
   [com.wsscode.async.async-cljs :refer [<? go-catch]]
   [heraldicon.entity.moderation :as moderation]
   [heraldicon.frontend.api :as api]
   [heraldicon.frontend.entity.core :as entity]
   [heraldicon.frontend.entity.form :as form]
   [heraldicon.frontend.language :refer [tr]]
   [heraldicon.frontend.message :as message]
   [heraldicon.frontend.modal :as modal]
   [heraldicon.frontend.repository.entity :as repository.entity]
   [heraldicon.frontend.repository.entity-for-editing :as entity-for-editing]
   [heraldicon.frontend.repository.entity-for-rendering :as entity-for-rendering]
   [heraldicon.frontend.user.session :as session]
   [re-frame.core :as rf]
   [reagent.core :as r]
   [taoensso.timbre :as log]))

(rf/reg-event-fx ::confirm
  (fn [{:keys [db]} [_ action entity-type entity-id options]]
    (let [session (session/data-from-db db)
          form-db-path (form/data-path entity-type)]
      (modal/clear)
      (modal/start-loading)
      (go-catch
       (try
         (let [{:keys [withheld]} (<? (api/call (case action
                                                  :withhold :withhold-entity
                                                  :reinstate :reinstate-entity
                                                  :report :report-entity)
                                                (assoc options :id entity-id)
                                                session))]
           (when (= action :report)
             (rf/dispatch-sync [:set (conj form-db-path :reported?) true]))
           (when (not= action :report)
             (rf/dispatch-sync [:set (conj form-db-path :withheld) withheld])
             ;; other views fetch the entity again and get its new state
             (rf/dispatch-sync [::repository.entity/invalidate-entities [entity-id]])
             (rf/dispatch-sync [::entity-for-rendering/invalidate-entities [entity-id]])
             (rf/dispatch-sync [::entity-for-editing/invalidate-entities [entity-id]]))
           (rf/dispatch [::message/set-success entity-type
                         (case action
                           :withhold :string.moderation/withheld-success
                           :reinstate :string.moderation/reinstated-success
                           :report :string.moderation/report-success)]))
         (catch :default e
           (log/error e "moderation action failed")
           (rf/dispatch [::message/set-error
                         entity-type
                         (or (:message (ex-data e)) (.-message e))]))
         (finally
           (modal/stop-loading))))
      {})))

(defn- confirm-content [action _entity-type _entity-id]
  (let [categories (if (= action :report)
                     moderation/report-categories
                     moderation/categories)
        options (r/atom {:category (first categories)
                         :note ""})]
    (fn [action entity-type entity-id]
      [:div {:style {:width "25em"
                     :max-width "80vw"}}
       [:p {:style {:margin-top 0}}
        [tr (case action
              :withhold :string.moderation/withhold-description
              :reinstate :string.moderation/reinstate-description
              :report :string.moderation/report-description)]
        (when (= action :report)
          [:<> " " [:a {:href "/terms/"
                        :target "_blank"}
                    [tr :string.terms/title]]])]
       (when (not= action :reinstate)
         [:div {:style {:margin-bottom "10px"}}
          [:label {:for "moderation-category"
                   :style {:display "block"}}
           [tr :string.moderation/reason]]
          [:select {:id "moderation-category"
                    :value (name (:category @options))
                    :on-change #(swap! options assoc :category (keyword (-> % .-target .-value)))}
           (into [:<>]
                 (map (fn [category]
                        ^{:key category}
                        [:option {:value (name category)}
                         (tr (moderation/category-label category))]))
                 categories)]])
       [:label {:for "moderation-note"
                :style {:display "block"}}
        [tr (if (= action :report)
              :string.moderation/comment
              :string.moderation/note)]
        " (" [tr :string.moderation/optional] ")"]
       [:textarea {:id "moderation-note"
                   :rows 3
                   :style {:width "100%"
                           :box-sizing "border-box"}
                   :value (:note @options)
                   :on-change #(swap! options assoc :note (-> % .-target .-value))}]
       [:div.buttons {:style {:display "flex"
                              :margin-top "10px"}}
        [:div {:style {:flex "auto"}}]
        [:button.button
         {:type "button"
          :style {:flex "initial"
                  :margin-left "10px"}
          :on-click #(modal/clear)}
         [tr :string.button/cancel]]
        [:button.button
         {:type "button"
          :class (when (= action :withhold)
                   "danger")
          :style {:flex "initial"
                  :margin-left "10px"}
          :on-click #(rf/dispatch [::confirm action entity-type entity-id
                                   ;; the API takes only plain values, no keywords
                                   (let [{:keys [category note]} @options
                                         category (name category)]
                                     (case action
                                       :withhold {:category category
                                                  :note note}
                                       :reinstate {:note note}
                                       :report {:category category
                                                :comment note}))])}
         [tr (case action
               :withhold :string.moderation/withhold
               :reinstate :string.moderation/reinstate
               :report :string.moderation/report)]]]])))

(rf/reg-event-fx ::invoke
  (fn [{:keys [db]} [_ action entity-type]]
    (let [form-db-path (form/data-path entity-type)
          entity-id (get-in db (conj form-db-path :id))]
      (modal/create
       [tr (case action
             :withhold :string.moderation/withhold
             :reinstate :string.moderation/reinstate
             :report :string.moderation/report)]
       [confirm-content action entity-type entity-id])
      {})))

(defn action [entity-type]
  (let [form-db-path (form/data-path entity-type)
        withheld @(rf/subscribe [:get (conj form-db-path :withheld)])
        ;; arms withheld because of a charge can still be withheld themselves
        directly-withheld? (and withheld
                                (not (:derived? withheld)))]
    (when (and @(rf/subscribe [::session/admin?])
               @(rf/subscribe [::entity/saved? form-db-path]))
      (if directly-withheld?
        {:title :string.moderation/reinstate
         :icon "fas fa-undo"
         :handler #(rf/dispatch [::invoke :reinstate entity-type])}
        {:title :string.moderation/withhold
         :icon "fas fa-ban"
         :destructive? true
         :handler #(rf/dispatch [::invoke :withhold entity-type])}))))

(defn report-action [entity-type]
  (let [form-db-path (form/data-path entity-type)]
    (when (and @(rf/subscribe [::session/logged-in?])
               @(rf/subscribe [::entity/saved? form-db-path]))
      (if @(rf/subscribe [:get (conj form-db-path :reported?)])
        {:title :string.moderation/reported
         :icon "fas fa-flag"
         :disabled? true}
        {:title :string.moderation/report
         :icon "fas fa-flag"
         :handler #(rf/dispatch [::invoke :report entity-type])}))))

(defn- icon-button [{:keys [title icon handler disabled?]} class]
  [:button.button.moderation {:type "button"
                              :class class
                              :disabled disabled?
                              :style {:flex "initial"
                                      :margin-right "5px"}
                              :title (tr title)
                              :aria-label (tr title)
                              :on-click handler}
   [:i {:class icon}]])

(defn buttons
  "The report button for users and the withhold or reinstate button for admins."
  [entity-type]
  (let [report (report-action entity-type)
        moderate (action entity-type)]
    [:<>
     (when report
       [icon-button report (when (:disabled? report)
                             "reported")])
     (when moderate
       [icon-button moderate (when (:destructive? moderate)
                               "withhold")])]))
