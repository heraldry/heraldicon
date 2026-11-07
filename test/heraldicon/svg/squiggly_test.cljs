(ns heraldicon.svg.squiggly-test
  (:require
   ["paper" :as paper]
   [cljs.test :refer-macros [deftest is testing use-fixtures]]
   [heraldicon.svg.squiggly :as squiggly]))

;; the parsed paths need a paper.js project to live in
(use-fixtures :once
  {:before (fn []
             (doto (paper/PaperScope.)
               (.setup (paper/Size. 500 500))))})

(deftest squiggly-path-without-points
  (testing "an edge shrunk away entirely stays as it is"
    (is (= (squiggly/squiggly-path nil) nil))
    (is (= (squiggly/squiggly-path "") ""))))

(deftest squiggly-path-is-deterministic
  (let [shape "M0,0 h40 v40 h-40 z"]
    (testing "the path seeds the jiggle"
      (is (= (squiggly/squiggly-path shape)
             (squiggly/squiggly-path (str shape "")))))
    (testing "an explicit seed works and changes the jiggle"
      (is (string? (squiggly/squiggly-path shape :seed 1)))
      (is (not= (squiggly/squiggly-path shape :seed 1)
                (squiggly/squiggly-path shape :seed 2))))))
