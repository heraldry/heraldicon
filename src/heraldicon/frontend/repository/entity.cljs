(ns heraldicon.frontend.repository.entity
  (:require
   [cljs.core.async :refer [go]]
   [com.wsscode.async.async-cljs :refer [<?]]
   [heraldicon.entity.id :as id]
   [heraldicon.frontend.api :as api]
   [heraldicon.frontend.entity.action.favorite :as favorite]
   [heraldicon.frontend.repository.core :as repository]
   [heraldicon.frontend.repository.query :as query]
   [heraldicon.frontend.user.session :as session]
   [re-frame.core :as rf]
   [taoensso.timbre :as log])
  (:require-macros [reagent.ratom :refer [reaction]]))

(def ^:private db-path-entity
  (conj repository/db-path-base :entity))

(defn- entity-path [entity-id version]
  (conj db-path-entity [entity-id version]))

(def ^:private db-path-latest-versions
  (conj repository/db-path-base :latest-versions))

(defn- latest-version-path [entity-id]
  (conj db-path-latest-versions entity-id))

(rf/reg-sub ::latest-version
  (fn [[_ entity-id] _]
    (rf/subscribe [:get (latest-version-path entity-id)]))

  (fn [version [_ _entity-id]]
    version))

(rf/reg-sub ::effective-version
  (fn [[_ entity-id _version] _]
    (rf/subscribe [::latest-version entity-id]))

  (fn [latest-version [_ _entity-id version]]
    (let [parsed-version (cond
                           (nil? version) nil
                           (int? version) version
                           (string? version) (let [n (js/parseInt version)]
                                               (if (js/isNaN n)
                                                 (throw (ex-info "Invalid version" {}))
                                                 n))
                           :else (throw (ex-info "Invalid version" {})))]
      (if (or (nil? parsed-version)
              (zero? parsed-version))
        latest-version
        parsed-version))))

(defn update-latest-versions [db entities]
  (let [version-map (into {}
                          (map (fn [{:keys [id version latest-version]}]
                                 [id (or latest-version version)]))
                          entities)]
    (update-in
     db db-path-latest-versions
     #(merge-with (fn [a b]
                    (if (and a b)
                      (max a b)
                      (or a b)))
                  % version-map))))

(rf/reg-event-db ::forget-latest-version
  (fn [db [_ entity-id]]
    ;; the next lookup without a version then fetches the latest one from the server,
    ;; rather than the latest one a list or an earlier fetch has seen
    (update-in db db-path-latest-versions dissoc entity-id)))

(rf/reg-event-db ::store
  (fn [db [_ {:keys [id version favorite-count is-user-favorite] :as entity}]]
    (-> db
        (assoc-in (entity-path id version) {:status :done
                                            :entity entity})
        (update-latest-versions [entity])
        (favorite/set-favorite-count id favorite-count)
        (favorite/set-is-user-favorite id is-user-favorite))))

(rf/reg-event-db ::store-error
  (fn [db [_ entity-id version error]]
    (assoc-in db (entity-path entity-id version) {:status :error
                                                  :error error})))

(defn- remove-cached-entity
  [db entity-id]
  (-> db
      (update-in db-path-entity
                 (fn [m]
                   (when (map? m)
                     (into {}
                           (remove (fn [[[id _version] _]]
                                     (= id entity-id)))
                           m))))
      (update-in db-path-latest-versions dissoc entity-id)))

(rf/reg-event-db ::invalidate-entities
  (fn [db [_ entity-ids]]
    (reduce remove-cached-entity db entity-ids)))

(defn- fetch-entity-api-function [entity-type]
  (case entity-type
    :heraldicon.entity.type/arms :fetch-arms
    :heraldicon.entity.type/charge :fetch-charge
    :heraldicon.entity.type/ribbon :fetch-ribbon
    :heraldicon.entity.type/collection :fetch-collection))

(defn- fetch [entity-id version session & {:keys [on-loaded]}]
  (go
    (let [query-id [::fetch entity-id version session]]
      (when-not (query/running? query-id)
        (query/register query-id)
        (try
          (let [entity (<? (api/call (fetch-entity-api-function (id/type-from-id entity-id))
                                     {:id entity-id
                                      :version version}
                                     session))]
            (when-not entity
              (throw (ex-info "Not found" {} :entity-not-found)))
            (rf/dispatch [::store entity])
            (when on-loaded
              (on-loaded entity)))
          (catch :default e
            (if (-> e ex-cause (= :entity-not-found))
              (log/info "fetch entity not found:" entity-id "version" version)
              (log/error e "fetch entity error"))
            (rf/dispatch [::store-error entity-id version e]))
          (finally
            (query/unregister query-id)))))))

(rf/reg-sub-raw ::data
  (fn [_app-db [_ entity-id version on-loaded]]
    (reaction
     (let [version @(rf/subscribe [::effective-version entity-id version])
           session @(rf/subscribe [::session/data])]
       (repository/async-query-data (entity-path entity-id version)
                                    (partial fetch entity-id version session)
                                    :on-loaded on-loaded)))))

(rf/reg-sub-raw ::newer-version
  ;; The newer version counts only once it has loaded: the latest version of
  ;; someone else's charge may be private or blocked.
  (fn [_app-db [_ entity-id version]]
    (reaction
     (let [latest-version @(rf/subscribe [::latest-version entity-id])]
       (when (and (pos-int? version)
                  latest-version
                  (< version latest-version))
         (let [{:keys [status entity]} @(rf/subscribe [::data entity-id latest-version])]
           (when (= status :done)
             entity)))))))
