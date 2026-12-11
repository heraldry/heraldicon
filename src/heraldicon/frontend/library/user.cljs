(ns heraldicon.frontend.library.user
  (:require
   [com.wsscode.async.async-cljs :refer [<? go-catch]]
   [heraldicon.avatar :as avatar]
   [heraldicon.entity.user :as entity.user]
   [heraldicon.frontend.api :as api]
   [heraldicon.frontend.element.arms-select :as arms-select]
   [heraldicon.frontend.element.charge-select :as charge-select]
   [heraldicon.frontend.element.collection-select :as collection-select]
   [heraldicon.frontend.language :refer [tr]]
   [heraldicon.frontend.library.arms.list :as library.arms.list]
   [heraldicon.frontend.library.charge.list :as library.charge.list]
   [heraldicon.frontend.library.collection.list :as library.collection.list]
   [heraldicon.frontend.message :as message]
   [heraldicon.frontend.modal :as modal]
   [heraldicon.frontend.repository.user :as repository.user]
   [heraldicon.frontend.repository.user-list :as repository.user-list]
   [heraldicon.frontend.status :as status]
   [heraldicon.frontend.title :as title]
   [heraldicon.frontend.user.form.avatar :as form.avatar]
   [heraldicon.frontend.user.session :as session]
   [re-frame.core :as rf]
   [reagent.core :as r]
   [reitit.frontend.easy :as reife]
   [taoensso.timbre :as log]))

(defn- view-charges-for-user [username]
  [charge-select/component
   library.charge.list/on-select
   {:filter-username username
    :hide-ownership-filter? true
    :default-list-mode :small
    :list-id [:charges-for-user-list username]}])

(defn- view-arms-for-user [username]
  [arms-select/component
   library.arms.list/on-select
   {:filter-username username
    :hide-ownership-filter? true
    :default-list-mode :small
    :list-id [:arms-for-user-list username]}])

(defn- view-collections-for-user [username]
  [collection-select/component
   library.collection.list/on-select
   {:filter-username username
    :hide-ownership-filter? true
    :default-list-mode :small
    :list-id [:collections-for-user-list username]}])

(rf/reg-event-fx ::change-ban
  (fn [{:keys [db]} [_ action username reason]]
    (let [session (session/data-from-db db)]
      (modal/clear)
      (modal/start-loading)
      (go-catch
       (try
         (<? (api/call (case action
                         :ban :ban-user
                         :unban :unban-user)
                       {:username username
                        :reason reason}
                       session))
         (rf/dispatch-sync [::repository.user/invalidate username])
         (rf/dispatch-sync [::repository.user-list/clear])
         (rf/dispatch [::message/set-success ::id (case action
                                                    :ban :string.moderation/banned-success
                                                    :unban :string.moderation/unbanned-success)])
         (catch :default e
           (log/error e "changing the ban failed")
           (rf/dispatch [::message/set-error ::id (or (:message (ex-data e)) (.-message e))]))
         (finally
           (modal/stop-loading))))
      {})))

(defn- ban-dialog [_action _username]
  (let [reason (r/atom "")]
    (fn [action username]
      [:div {:style {:width "25em"
                     :max-width "80vw"}}
       [:p {:style {:margin-top 0}}
        [tr (case action
              :ban :string.moderation/ban-description
              :unban :string.moderation/unban-description)]]
       (when (= action :ban)
         [:<>
          [:label {:for "ban-reason"
                   :style {:display "block"}}
           [tr :string.moderation/ban-reason]]
          [:textarea {:id "ban-reason"
                      :rows 4
                      :style {:width "100%"
                              :box-sizing "border-box"}
                      :value @reason
                      :on-change #(reset! reason (-> % .-target .-value))}]])
       [:div.buttons {:style {:display "flex"
                              :margin-top "10px"}}
        [:div {:style {:flex "auto"}}]
        [:button.button {:type "button"
                         :style {:flex "initial"
                                 :margin-left "10px"}
                         :on-click #(modal/clear)}
         [tr :string.button/cancel]]
        [:button.button {:type "button"
                         :class (when (= action :ban)
                                  "danger")
                         :disabled (and (= action :ban)
                                        (empty? (.trim @reason)))
                         :style {:flex "initial"
                                 :margin-left "10px"}
                         :on-click #(rf/dispatch [::change-ban action username @reason])}
         [tr (case action
               :ban :string.moderation/ban
               :unban :string.moderation/unban)]]]])))

(defn- ban-button [{:keys [username banned?]}]
  (let [action (if banned?
                 :unban
                 :ban)
        title (case action
                :ban :string.moderation/ban
                :unban :string.moderation/unban)]
    [:button.button {:type "button"
                     :class (when (= action :ban)
                              "danger")
                     :style {:width "auto"}
                     :on-click #(modal/create [tr title] [ban-dialog action username])}
     [tr title]]))

(defn- banned-notice []
  [:div {:style {:padding "20px"
                 :max-width "40em"
                 :margin "auto"}}
   [:h3 [:i.fas.fa-ban] " " [tr :string.moderation/banned-title]]
   [:p [tr :string.moderation/banned-description]]
   [:p [:a {:href "/terms/"} [tr :string.terms/title]]]])

(defn- user-info-header [user-info-data {:keys [editable?]}]
  (let [has-avatar? (some? (:avatar-key user-info-data))]
    [:div {:style {:grid-area "user-info"
                   :padding-top "10px"}}
     [:h2 {:style {:margin "0 0 10px 0"}}
      (:username user-info-data)
      (when (:banned? user-info-data)
        [:span {:style {:color "#d40"
                        :font-size "0.7em"
                        :margin-left "10px"}}
         [:i.fas.fa-ban] " " [tr :string.moderation/banned]])]
     [message/display ::id]
     [:div {:style {:display "flex"
                    :align-items "flex-start"
                    :gap "15px"}}
      [:img {:src (avatar/url-from-user user-info-data)
             :style (merge {:width "80px"
                            :height "80px"}
                           (avatar/shape-style (:uncropped-avatar? user-info-data)))}]
      (when editable?
        [:div {:style {:display "flex"
                       :flex-direction "column"
                       :gap "5px"}}
         [form.avatar/upload-button {:has-avatar? has-avatar?}]
         (when has-avatar?
           [:button.button.danger {:type "button"
                                   :on-click #(rf/dispatch [::form.avatar/remove])
                                   :style {:width "auto"}}
            [tr :string.user.avatar/remove]])])
      (when @(rf/subscribe [::session/admin?])
        [ban-button user-info-data])]]))

(defn- user-display [username & {:keys [editable?]}]
  [status/default
   (rf/subscribe [::repository.user/data username])
   (fn [{user-info-data :user}]
     (let [username (:username user-info-data)]
       (rf/dispatch [::title/set username])
       (if (and (:banned? user-info-data)
                (not @(rf/subscribe [::session/admin?])))
         [:<>
          [:h2 {:style {:margin "10px 20px"}} username]
          [banned-notice]]
         [:div {:style {:display "grid"
                        :grid-gap "10px"
                        :grid-template-columns "[start] minmax(10em, 25%) [first] minmax(10em, 50%) [second] minmax(10em, 25%) [end]"
                        :grid-template-rows "[top] auto [middle] 1fr [bottom]"
                        :grid-template-areas "'user-info user-info user-info'
                                       'collections arms charges'"
                        :padding-left "20px"
                        :padding-right "10px"
                        :height "100%"}}
          [user-info-header user-info-data {:editable? editable?}]
          [:div.no-scrollbar {:style {:grid-area "collections"
                                      :overflow-y "scroll"}}
           [:h4 [tr :string.entity/collections]]
           [view-collections-for-user username]]
          [:div.no-scrollbar {:style {:grid-area "arms"
                                      :overflow-y "scroll"}}
           [:h4 [tr :string.entity/arms]]
           [view-arms-for-user username]]
          [:div.no-scrollbar {:style {:grid-area "charges"
                                      :overflow-y "scroll"}}
           [:h4 [tr :string.entity/charges]]
           [view-charges-for-user username]]])))])

(defn details-view [{{{:keys [username]} :path} :parameters}]
  [user-display username])

(defn editable-details-view [{{{:keys [username]} :path} :parameters}]
  [user-display username :editable? true])

(defn- link-to-user [{:keys [username]}]
  [:a {:href (reife/href :route.user/details {:username username})}
   username])

(defn list-view []
  (rf/dispatch [::title/set :string.menu/users])
  [:div {:style {:padding "15px"}}
   (when (entity.user/admin? @(rf/subscribe [::session/data]))
     [status/default
      (rf/subscribe [::repository.user-list/data])
      (fn [{:keys [users]}]
        (into [:ul]
              (map (fn [user]
                     [:li (link-to-user user)
                      (when (:banned? user)
                        [:span {:style {:color "#d40"
                                        :margin-left "8px"}}
                         [:i.fas.fa-ban] " " [tr :string.moderation/banned]])]))
              (sort-by :username users)))])])
