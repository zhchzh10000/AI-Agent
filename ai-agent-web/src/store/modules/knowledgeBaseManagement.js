const state = {
  treeId: null,
}

const mutations = {
  SET_TREE: (state, data) => {
    state.treeId = data
  },
}

export default {
  namespaced: true,
  state,
  mutations,
}
