(ns heraldicon.frontend.message
  (:require
   [heraldicon.frontend.language :refer [tr]]
   [heraldicon.frontend.macros :as macros]
   [re-frame.core :as rf]))

(def ^:private db-path-base
  [:messages])

(rf/reg-sub ::message
  (fn [db [_ message-id]]
    (get-in db (conj db-path-base message-id))))

(rf/reg-sub ::error?
  (fn [db [_ message-id]]
    (= (get-in db (conj db-path-base message-id :type))
       :error)))

(defn- set-message [db message-id type message & [data]]
  (assoc-in db (conj db-path-base message-id) (cond-> {:type type
                                                       :message message}
                                                data (assoc :data data))))

(macros/reg-event-db ::set-success
  (fn [db [_ message-id message]]
    (set-message db message-id :success message)))

(macros/reg-event-db ::set-error
  (fn [db [_ message-id message data]]
    (set-message db message-id :error message data)))

(macros/reg-event-db ::clear
  (fn [db [_ message-id]]
    (update-in db db-path-base (fn [messages]
                                 (into {}
                                       (keep (fn [[k v]]
                                               (when-not (or (= k message-id)
                                                             (and (map? k)
                                                                  (-> k :parent (= message-id))))
                                                 [k v])))
                                       messages)))))

(macros/reg-event-db ::clear-all
  (fn [db _]
    (assoc-in db db-path-base nil)))

(defn display
  "Displays the message, render-data-fn renders the data of a message, if any."
  [message-id & {:keys [render-data-fn]}]
  (let [{:keys [type message data]} @(rf/subscribe [::message message-id])]
    [:<>
     (when message
       [:div {:class (case type
                       :success "success-message"
                       :error "error-message")}
        [tr message]
        (when (and data render-data-fn)
          [render-data-fn data])])]))
