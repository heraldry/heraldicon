(ns heraldicon.frontend.repository.entity-for-editing
  (:require
   [cljs.core.async :refer [go]]
   [com.wsscode.async.async-cljs :refer [<? go-catch]]
   [heraldicon.frontend.api :as api]
   [heraldicon.frontend.http :as http]
   [heraldicon.frontend.library.charge.processing :as processing]
   [heraldicon.frontend.repository.core :as repository]
   [heraldicon.frontend.repository.entity :as entity]
   [heraldicon.frontend.repository.query :as query]
   [heraldicon.frontend.user.session :as session]
   [heraldicon.math.bounding-box :as bb]
   [heraldicon.svg.core :as svg]
   [heraldicon.util.core :as util]
   [re-frame.core :as rf]
   [taoensso.timbre :as log])
  (:require-macros [reagent.ratom :refer [reaction]]))

(def ^:private db-path-entity-for-editing
  (conj repository/db-path-base :entity-for-editing))

(defn- entity-for-editing-path [entity-id version]
  (conj db-path-entity-for-editing [entity-id version]))

(rf/reg-event-db ::store
  (fn [db [_ {:keys [id version] :as entity}]]
    (assoc-in db (entity-for-editing-path id version) {:status :done
                                                       :entity entity})))

(rf/reg-event-db ::store-error
  (fn [db [_ entity-id version error]]
    (assoc-in db (entity-for-editing-path entity-id version) {:status :error
                                                              :error error})))

(defn- remove-cached-entity
  [db entity-id]
  (update-in db db-path-entity-for-editing
             (fn [m]
               (when (map? m)
                 (into {}
                       (remove (fn [[[id _version] _]]
                                 (= id entity-id)))
                       m)))))

(rf/reg-event-db ::invalidate-entities
  (fn [db [_ entity-ids]]
    (reduce remove-cached-entity db entity-ids)))

(defmulti ^:private load-editing-data :type)

(defmethod load-editing-data :heraldicon.entity.type/charge [entity]
  (go-catch
   (let [edn-data (get-in entity [:data :edn-data])
         svg-data (get-in entity [:data :svg-data])]
     (cond-> entity
       (not edn-data) (assoc-in [:data :edn-data] (svg/add-ids (<? (http/fetch (-> entity :data :edn-data-url)))))
       (not svg-data) (assoc-in [:data :svg-data] (<? (http/fetch (-> entity :data :svg-data-url))))))))

(defmethod load-editing-data :default [entity]
  (go entity))

(defmulti ^:private prepare-entity-data-for-saving :type)

(defmethod prepare-entity-data-for-saving :heraldicon.entity.type/charge [entity]
  (go-catch
   (let [{:keys [svg-data edn-data colours]} (:data entity)
         ;; colours can have changed whether they're drawn since the last measurement
         entity (if (and svg-data
                         (:data edn-data))
                  (try
                    (let [{:keys [data bounding-box shapes]} (<? (processing/measure-charge-data
                                                                  svg-data colours (:data edn-data)))]
                      (update-in entity [:data :edn-data] assoc
                                 :data data
                                 :width (bb/width bounding-box)
                                 :height (bb/height bounding-box)
                                 :shapes shapes))
                    (catch :default e
                      (log/error e "measure charge error" {:id (:id entity)})
                      entity))
                  entity)]
     (update-in entity [:data :edn-data] svg/strip-ids))))

(defmethod prepare-entity-data-for-saving :default [entity]
  (go entity))

(defn- prepare-for-editing [entity]
  (go
    (let [query-id [::prepare-for-editing (:id entity) (:version entity)]]
      (when-not (query/running? query-id)
        (query/register query-id)
        (try
          (let [updated-entity (<? (load-editing-data entity))]
            (rf/dispatch [::store updated-entity]))
          (catch :default e
            (log/error e "fetching entity data for editing error")
            (rf/dispatch [::store-error (:id entity) (:version entity) e]))
          (finally
            (query/unregister query-id)))))))

(defn- fetch-entity-for-editing [entity-id version]
  (let [{:keys [status entity error]} @(rf/subscribe [::entity/data entity-id version])]
    (case status
      :done (prepare-for-editing entity)
      :error (rf/dispatch [::store-error entity-id version error])
      nil)))

(rf/reg-sub-raw ::data
  (fn [_app-db [_ entity-id version]]
    (reaction
     (let [version @(rf/subscribe [::entity/effective-version entity-id version])]
       (repository/async-query-data (entity-for-editing-path entity-id version)
                                    (partial fetch-entity-for-editing entity-id version))))))

(defn- save-entity-api-function [entity-type]
  (case entity-type
    :heraldicon.entity.type/arms :save-arms
    :heraldicon.entity.type/charge :save-charge
    :heraldicon.entity.type/ribbon :save-ribbon
    :heraldicon.entity.type/collection :save-collection))

(rf/reg-event-fx ::save
  (fn [{:keys [db]} [_ entity {:keys [on-start on-complete on-success on-error]}]]
    (let [session (session/data-from-db db)]
      (go
        (when on-start
          (on-start))
        (try
          (let [entity (<? (prepare-entity-data-for-saving entity))
                new-entity (<? (api/call
                                (save-entity-api-function (:type entity))
                                entity session))
                form-data (util/deep-merge-with
                           (fn [_left right]
                             right)
                           entity new-entity)]
            (rf/dispatch [::entity/store new-entity])
            (rf/dispatch [::store form-data])

            (when on-success
              (on-success form-data)))

          (catch :default e
            (log/error e "save entity error")
            (when on-error
              (on-error e)))

          (finally
            (when on-complete
              (on-complete)))))
      {})))
