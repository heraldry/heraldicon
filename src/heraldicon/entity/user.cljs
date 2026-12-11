(ns heraldicon.entity.user
  (:require
   [heraldicon.config :as config]))

(defn admin? [user]
  (-> user :username ((config/get :admins))))

;; Permissions are stored with the user, see users.permissions:
;; :read-all-charges - read every charge, also other users' private ones
;; :bulk-report - report without the hourly limit and without decision emails
;; :block - block and unblock content
;; :read-all-texts - read the names and texts of every entity, also private ones
;; :read-deleted-assets - read the content of the deleted-assets system user
(defn permission? [user permission]
  (contains? (:permissions user) permission))
