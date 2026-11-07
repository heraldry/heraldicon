(ns heraldicon.heraldry.field-test
  (:require
   [cljs.test :refer-macros [deftest is testing]]
   [heraldicon.heraldry.field.core :as field]))

(deftest default-fields-for-all-base-fields
  (testing "every base field the layout options allow gets a default subfield"
    (doseq [field-type [:chequy :paly :barry :bendy :bendy-sinister :chevronny :gyronny-n :quarterly]
            num-base-fields [2 12 16]]
      (let [fields (field/raw-default-fields (keyword "heraldry.field.type" (name field-type))
                                             16 16 num-base-fields 1)]
        (is (= (count (remove #(= (:type %) :heraldry.subfield.type/reference) fields))
               (if (= field-type :chequy)
                 num-base-fields
                 (min num-base-fields (count fields))))
            (str field-type " with " num-base-fields " base fields"))))))
