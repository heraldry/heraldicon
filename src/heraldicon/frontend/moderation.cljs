(ns heraldicon.frontend.moderation
  (:require
   [clojure.string :as str]
   [com.wsscode.async.async-cljs :refer [<? go-catch]]
   [heraldicon.entity.moderation :as moderation]
   [heraldicon.frontend.api :as api]
   [heraldicon.frontend.language :refer [tr]]
   [heraldicon.frontend.message :as message]
   [heraldicon.frontend.modal :as modal]
   [heraldicon.frontend.status :as status]
   [heraldicon.frontend.title :as title]
   [heraldicon.frontend.user.session :as session]
   [re-frame.core :as rf]
   [reagent.core :as r]
   [taoensso.timbre :as log]))

(def ^:private db-path
  [:moderation])

(def ^:private type-path
  {"arms" "/arms/"
   "charge" "/charges/"
   "ribbon" "/ribbons/"
   "collection" "/collections/"})

(rf/reg-fx ::fetch
  (fn [[session username]]
    (go-catch
     (try
       (let [reports (:items (<? (api/call :fetch-reports {} session)))
             actions (:items (<? (api/call :fetch-moderation-actions
                                           (cond-> {}
                                             (not (str/blank? username)) (assoc :username username))
                                           session)))]
         (rf/dispatch [:set (conj db-path :data) {:reports reports
                                                  :actions actions}]))
       (catch :default e
         (log/error e "fetching moderation data failed")
         (rf/dispatch [::message/set-error ::id (or (:message (ex-data e)) (.-message e))]))))))

(rf/reg-event-fx ::fetch
  (fn [{:keys [db]} _]
    {::fetch [(session/data-from-db db)
              (get-in db (conj db-path :username))]}))

(rf/reg-fx ::dismiss
  (fn [[session report-id reason]]
    (go-catch
     (try
       (<? (api/call :dismiss-report (cond-> {:id report-id}
                                       (not (str/blank? reason)) (assoc :reason reason))
                     session))
       (rf/dispatch [::fetch])
       (catch :default e
         (log/error e "dismissing report failed")
         (rf/dispatch [::message/set-error ::id (or (:message (ex-data e)) (.-message e))]))))))

(rf/reg-event-fx ::dismiss
  (fn [{:keys [db]} [_ report-id reason]]
    {::dismiss [(session/data-from-db db) report-id reason]}))

(defn- dismiss-content [_report-id]
  (let [reason (r/atom "")]
    (fn [report-id]
      [:div {:style {:width "25em"
                     :max-width "80vw"}}
       [:p {:style {:margin-top 0}}
        [tr :string.moderation/dismiss-description]]
       [:label {:for "moderation-dismiss-reason"
                :style {:display "block"}}
        [tr :string.moderation/dismiss-reason]
        " (" [tr :string.moderation/optional] ")"]
       [:textarea {:id "moderation-dismiss-reason"
                   :rows 3
                   :style {:width "100%"
                           :box-sizing "border-box"}
                   :value @reason
                   :on-change #(reset! reason (-> % .-target .-value))}]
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
          :style {:flex "initial"
                  :margin-left "10px"}
          :on-click (fn []
                      (modal/clear)
                      (rf/dispatch [::dismiss report-id @reason]))}
         [tr :string.moderation/dismiss]]]])))

(defn- date [iso-string]
  (some-> iso-string (subs 0 10)))

(def ^:private wrapping-style
  {:white-space "normal"
   :max-width "25vw"})

(defn- entity-link [{:keys [entity-id entity-type entity-name entity-withheld]}]
  (let [raw-id (some-> entity-id (str/split #":" 2) last)]
    [:div {:style wrapping-style}
     (if entity-name
       [:a {:href (str (type-path entity-type) raw-id "/")}
        entity-name]
       [:span entity-type " " raw-id " (" [tr :string.moderation/deleted-content] ")"])
     (when entity-withheld
       [:<> " "
        [:span {:title (tr (moderation/category-label (:category entity-withheld)))}
         [:i.fas.fa-ban]]])]))

(defn- user-link [username]
  (when username
    [:a {:href (str "/users/" username)}
     username]))

(defn- reason [category]
  (when-let [label (moderation/category-label category)]
    [:span {:title (tr label)
            :style {:cursor "help"}}
     (name category)]))

(defn- free-text [text & {:keys [style]}]
  (when-not (str/blank? text)
    [:div {:style (merge wrapping-style {:min-width "15em"} style)}
     text]))

(def ^:private cell-style
  {:padding "4px 16px 4px 0"
   :vertical-align "top"
   :text-align "left"
   :white-space "nowrap"})

(defn- table [headers rows]
  [:table {:style {:border-collapse "collapse"}}
   [:thead
    (into [:tr]
          (map (fn [header]
                 [:th {:style cell-style}
                  (when header
                    [tr header])]))
          headers)]
   (into [:tbody]
         (map (fn [{:keys [key cells]}]
                (into ^{:key key} [:tr]
                      (map (fn [cell]
                             [:td {:style cell-style} cell]))
                      cells)))
         rows)])

(defn- reports [items]
  [:<>
   [:h3 [tr :string.moderation/open-reports]]
   (if (empty? items)
     [:p [tr :string.moderation/no-open-reports]]
     [table
      [:string.moderation/date :string.moderation/content :string.moderation/author
       :string.moderation/reason :string.moderation/comment :string.moderation/reporter nil]
      (map (fn [{:keys [id created-at entity-owner category comment reporter] :as report}]
             {:key id
              :cells [(date created-at)
                      [entity-link report]
                      [user-link entity-owner]
                      [reason category]
                      [free-text comment]
                      [user-link reporter]
                      [:button.button {:type "button"
                                       :on-click #(modal/create
                                                   [tr :string.moderation/dismiss]
                                                   [dismiss-content id])}
                       [tr :string.moderation/dismiss]]]})
           items)])])

(defn- actions [items]
  [:<>
   [:h3 [tr :string.moderation/record]]
   [:form {:style {:margin-bottom "10px"}
           :on-submit (fn [event]
                        (.preventDefault event)
                        (rf/dispatch [::fetch]))}
    [:input {:type "text"
             :placeholder (tr :string.moderation/filter-author)
             :value (or @(rf/subscribe [:get (conj db-path :username)]) "")
             :on-change #(rf/dispatch-sync [:set (conj db-path :username) (-> % .-target .-value)])}]]
   (if (empty? items)
     [:p [tr :string.moderation/no-actions]]
     [table
      [:string.moderation/date :string.moderation/action :string.moderation/content
       :string.moderation/author :string.moderation/reason :string.moderation/note
       :string.moderation/by]
      (map (fn [{:keys [id created-at action username category note report-comment moderator] :as item}]
             {:key id
              :cells [(date created-at)
                      (case action
                        :withhold [tr :string.moderation/withhold]
                        :reinstate [tr :string.moderation/reinstate]
                        :dismiss [tr :string.moderation/dismiss]
                        (name action))
                      [entity-link item]
                      [user-link username]
                      [reason category]
                      [:<>
                       ;; the reporter's words, then the admin's
                       [free-text report-comment :style {:font-style "italic"}]
                       [free-text note]]
                      moderator]})
           items)])])

(defn view []
  (rf/dispatch [::title/set :string.menu/moderation])
  (if-not @(rf/subscribe [::session/admin?])
    [status/not-found]
    (let [data @(rf/subscribe [:get (conj db-path :data)])]
      (when-not data
        (rf/dispatch [::fetch]))
      [:div {:style {:padding "10px 20px"}}
       [message/display ::id]
       (if data
         [:<>
          [reports (:reports data)]
          [actions (:actions data)]]
         [status/loading])])))
