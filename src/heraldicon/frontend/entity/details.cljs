(ns heraldicon.frontend.entity.details
  (:require
   [cljs.core.async :refer [go]]
   [clojure.string :as str]
   [com.wsscode.async.async-cljs :refer [<?]]
   [heraldicon.entity.id :as id]
   [heraldicon.entity.moderation :as moderation]
   [heraldicon.frontend.entity.action.copy-to-new :as copy-to-new]
   [heraldicon.frontend.entity.form :as form]
   [heraldicon.frontend.history.core :as history]
   [heraldicon.frontend.language :refer [tr]]
   [heraldicon.frontend.macros :as macros]
   [heraldicon.frontend.message :as message]
   [heraldicon.frontend.modal :as modal]
   [heraldicon.frontend.repository.entity :as entity]
   [heraldicon.frontend.repository.entity-for-editing :as entity-for-editing]
   [heraldicon.frontend.status :as status]
   [heraldicon.frontend.user.session :as session]
   [heraldicon.localization.string :as string]
   [re-frame.core :as rf]
   [reitit.frontend.easy :as reife]))

(defn- int-version [version]
  (if (nil? version)
    version
    (let [n (js/parseInt version)]
      (if (js/isNaN n)
        nil
        n))))

(defn- details-route [entity-type]
  (case entity-type
    :heraldicon.entity.type/arms :route.arms.details/by-id-and-version
    :heraldicon.entity.type/charge :route.charge.details/by-id-and-version
    :heraldicon.entity.type/ribbon :route.ribbon.details/by-id-and-version
    :heraldicon.entity.type/collection :route.collection.details/by-id-and-version))

;; TODO: there probably is a better way to do this
;; but it needs to be outside a subscription, so saving doesn't cause it to
;; write the old, unchanged entity of id/version to the history when saving
;; changes the id/version
(defn- prepare-for-editing [entity-id version]
  (let [entity-type (id/type-from-id entity-id)
        form-db-path (form/data-path entity-type)
        current-id @(rf/subscribe [:get (conj form-db-path :id)])
        current-version @(rf/subscribe [:get (conj form-db-path :version)])
        version (int-version version)]
    (when (not= [entity-id version]
                [current-id current-version])
      (let [{:keys [status entity]} @(rf/subscribe [::entity-for-editing/data entity-id version])]
        (when (= status :done)
          (when (not= [(:id entity) (:version entity)]
                      [current-id current-version])
            (rf/dispatch-sync [:set form-db-path entity]))
          (reife/replace-state (details-route entity-type) {:id (id/for-url entity-id)
                                                            :version (:version entity)}))))))

(defn- clear-history-on-new-identifier [form-db-path entity-id]
  (when @(rf/subscribe [::history/identifier-changed? form-db-path entity-id])
    (rf/dispatch-sync [::history/clear form-db-path entity-id])))

(defn- withheld-notice [{:keys [category derived? owner-banned?]}]
  [:div {:style {:padding "20px"
                 :max-width "40em"
                 :margin "auto"}}
   [:h3 [:i.fas.fa-ban] " " [tr (if owner-banned?
                                  :string.moderation/owner-banned-title
                                  :string.moderation/withheld-title)]]
   [:p [tr (cond
             owner-banned? :string.moderation/owner-banned-description
             derived? :string.moderation/withheld-because-of-charge
             :else :string.moderation/withheld-description)]]
   (when-let [label (moderation/category-label category)]
     [:p [tr :string.moderation/reason] ": " [tr label]])
   [:p [:a {:href "/terms/"} [tr :string.terms/title]]]])

(defn by-id-view [entity-id version component-fn]
  (let [entity-type (id/type-from-id entity-id)
        form-db-path (form/data-path entity-type)]
    (prepare-for-editing entity-id version)
    (clear-history-on-new-identifier form-db-path entity-id)
    [status/default
     (rf/subscribe [::entity-for-editing/data entity-id version])
     (fn [_]
       (cond
         (not version) [status/loading]
         ;; a banned user's charges and ribbons still load, other users' arms
         ;; render them; their own pages show the notice
         (and @(rf/subscribe [:get (conj form-db-path :owner-banned?)])
              (not @(rf/subscribe [::session/admin?]))) [withheld-notice {:owner-banned? true}]
         :else [component-fn form-db-path]))
     :on-error (fn [error]
                 (cond
                   (-> error ex-cause (= :entity-not-found)) [status/not-found]
                   (-> error ex-data :type (= :client-entity-withheld)) [withheld-notice (-> error ex-data :data)]
                   :else [status/error-display]))]))

(defn- load-new-entity-data [entity-type generate-data-fn target-path]
  (if @(rf/subscribe [::copy-to-new/copy-data entity-type])
    (rf/dispatch [::copy-to-new/copy entity-type target-path])
    (go
      (rf/dispatch [:set target-path (<? (generate-data-fn))]))))

(rf/reg-sub ::nil?
  (fn [db [_ path]]
    (nil? (get-in db path))))

(defn create-view [entity-type component-fn generate-data-fn]
  (let [form-db-path (form/data-path entity-type)
        currently-nil? @(rf/subscribe [::nil? form-db-path])
        current-id @(rf/subscribe [:get (conj form-db-path :id)])
        loading? (or currently-nil?
                     current-id)]
    (clear-history-on-new-identifier form-db-path nil)
    (if loading?
      (do
        (load-new-entity-data entity-type generate-data-fn form-db-path)
        [status/loading])
      [component-fn form-db-path])))

(rf/reg-fx ::replace-route
  (fn [[route params]]
    (reife/replace-state route params)))

(macros/reg-event-fx ::replace-data
  (fn [{:keys [db]} [_ {entity-id :id
                        version :version
                        :as entity}]]
    (let [entity-type (id/type-from-id entity-id)
          form-db-path (form/data-path entity-type)]
      {:db (assoc-in db form-db-path entity)
       ::replace-route [(details-route entity-type)
                        {:id (id/for-url entity-id)
                         :version version}]})))

(rf/reg-event-fx ::save
  (fn [{:keys [db]} [_ entity-type]]
    (let [form-db-path (form/data-path entity-type)
          entity (get-in db form-db-path)]
      {:fx [[:dispatch [::entity-for-editing/save
                        entity
                        {:on-start #(modal/start-loading)
                         :on-complete #(modal/stop-loading)
                         :on-success (fn [form-data]
                                       (rf/dispatch-sync [::replace-data form-data])
                                       (let [message (case entity-type
                                                       :heraldicon.entity.type/arms :string.user.message/arms-saved
                                                       :heraldicon.entity.type/charge :string.user.message/charge-saved
                                                       :heraldicon.entity.type/ribbon :string.user.message/ribbon-saved
                                                       :heraldicon.entity.type/collection :string.user.message/collection-saved)]
                                         (rf/dispatch-sync [::message/set-success
                                                            entity-type
                                                            (string/concat message " " (:version form-data))])))
                         :on-error (fn [error]
                                     (let [{:keys [message type data]} (ex-data error)
                                           message (if (str/blank? message)
                                                     (.-message error)
                                                     message)
                                           message (if (= message "API error: 413")
                                                     "Too large."
                                                     message)]
                                       (if (= type :client-private-assets-in-public-entity)
                                         (rf/dispatch [::message/set-error entity-type
                                                       :string.user.message/private-assets-in-public-entity
                                                       data])
                                         (rf/dispatch [::message/set-error entity-type message]))))}]]]})))

(defn- withheld-banner [entity-id]
  (let [form-db-path (form/data-path (id/type-from-id entity-id))
        {:keys [category derived?]} @(rf/subscribe [:get (conj form-db-path :withheld)])
        owner-banned? @(rf/subscribe [:get (conj form-db-path :owner-banned?)])]
    [:<>
     (when owner-banned?
       [:div.banner.warning
        [:i.fas.fa-ban]
        [:span [tr :string.moderation/banner-owner-banned]]])
     (when category
       [:div.banner.warning
        [:i.fas.fa-ban]
        [:span
         [tr (if derived?
               :string.moderation/banner-withheld-because-of-charge
               :string.moderation/banner-withheld)]
         " "
         [tr :string.moderation/reason] ": " [tr (moderation/category-label category)]]])]))

(defn- outdated-version-banner [entity-id version on-select]
  (when entity-id
    (when (not= version
                @(rf/subscribe [::entity/latest-version entity-id]))
      [:div.banner.warning
       [:i.fas.fa-exclamation-circle #_{:style {:color ""}}]
       ;; the span keeps the text inline, flex would drop the whitespace before the link
       [:span
        [tr (case (id/type-from-id entity-id)
              :heraldicon.entity.type/arms :string.banner/outdated-version-arms
              :heraldicon.entity.type/charge :string.banner/outdated-version-charge
              :heraldicon.entity.type/ribbon :string.banner/outdated-version-ribbon
              :heraldicon.entity.type/collection :string.banner/outdated-version-collection)]
        " "
        [:a on-select
         [tr :string.banner/open-latest-version]]]])))

(defn latest-version-banner [entity-id version on-select]
  (when entity-id
    [:<>
     [withheld-banner entity-id]
     [outdated-version-banner entity-id version on-select]]))
